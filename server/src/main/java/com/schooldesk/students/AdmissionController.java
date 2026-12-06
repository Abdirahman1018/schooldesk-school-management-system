package com.schooldesk.students;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Restricted England admission-register details and parent contacts. */
@RestController
@RequestMapping("/api/admissions")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
public class AdmissionController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AdmissionController(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public record ParentContact(@NotBlank @Size(max = 160) String fullName,
            @Size(max = 40) String relationship, @NotBlank @Size(max = 255) String address,
            @Size(max = 30) String telephone, @Size(max = 30) String emergencyTelephone,
            boolean normallyLivesWithPupil) { }

    public record AdmissionRequest(@NotBlank @Size(max = 100) String legalForename,
            @Size(max = 160) String middleNames,
            @NotBlank @Size(max = 100) String legalSurname,
            @Size(max = 100) String preferredSurname,
            @Size(max = 100) String formerSurname,
            @Size(max = 13) String upn,
            @Size(max = 10) String homePostcode,
            @Size(max = 100) String knownAs,
            @NotBlank @Size(max = 255) String pupilAddress,
            @NotBlank @Size(max = 20) String sex, @NotNull LocalDate dateOfBirth,
            @NotNull LocalDate admissionDate, @Size(max = 160) String previousSchoolName,
            @Size(max = 255) String previousSchoolAddress,
            @NotEmpty @Size(max = 8) List<@NotNull @Valid ParentContact> parents,
            @Size(max = 500) String changeReason) { }

    @GetMapping
    public List<Map<String, Object>> listStudents() {
        return jdbc.queryForList("""
                SELECT s.student_id AS studentId, s.student_name AS studentName, s.grade,
                       s.class_name AS className, s.status,
                       (d.student_id IS NOT NULL) AS admissionDetailsComplete,
                       (SELECT COUNT(*) FROM student_parent_contacts p WHERE p.student_id=s.student_id) AS parentCount
                FROM students s
                LEFT JOIN student_admission_details d ON d.student_id=s.student_id
                ORDER BY s.status, s.grade, s.student_name LIMIT 5001
                """);
    }

    @GetMapping("/{studentId}")
    public Map<String, Object> get(@PathVariable String studentId) {
        Map<String, Object> student;
        try {
            student = jdbc.queryForMap("""
                    SELECT student_id AS studentId, student_name AS fullName, address AS pupilAddress,
                           grade, class_name AS className, status
                    FROM students WHERE student_id=?
                    """, studentId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student record not found.");
        }
        List<Map<String, Object>> details = jdbc.queryForList("""
                SELECT known_as AS knownAs, legal_forename AS legalForename,
                       middle_names AS middleNames, legal_surname AS legalSurname,
                       preferred_surname AS preferredSurname, former_surname AS formerSurname,
                       upn, home_postcode AS homePostcode, sex, date_of_birth AS dateOfBirth,
                       admission_date AS admissionDate, previous_school_name AS previousSchoolName,
                       previous_school_address AS previousSchoolAddress
                FROM student_admission_details WHERE student_id=?
                """, studentId);
        List<Map<String, Object>> parents = jdbc.queryForList("""
                SELECT full_name AS fullName, relationship_to_pupil AS relationship,
                       address, telephone, emergency_telephone AS emergencyTelephone,
                       normally_lives_with AS normallyLivesWithPupil
                FROM student_parent_contacts WHERE student_id=? ORDER BY id
                """, studentId);
        Map<String, Object> result = new LinkedHashMap<>(student);
        result.put("admissionDetails", details.isEmpty() ? null : details.get(0));
        result.put("parents", parents);
        return result;
    }

    @GetMapping("/{studentId}/amendments")
    public List<Map<String, Object>> amendments(@PathVariable String studentId) {
        return jdbc.queryForList("""
                SELECT a.id AS amendmentId, a.reason, a.changed_by AS changedBy,
                       a.changed_at AS changedAt, v.field_name AS fieldName,
                       v.previous_value AS previousValue, v.new_value AS newValue
                FROM admission_register_amendments a
                LEFT JOIN admission_register_amendment_values v ON v.amendment_id=a.id
                WHERE a.student_id=?
                ORDER BY a.changed_at DESC, v.field_name
                """, studentId);
    }

    @PutMapping("/{studentId}")
    @Transactional
    public Map<String, Object> save(@PathVariable String studentId,
            @Valid @RequestBody AdmissionRequest request, Authentication actor) {
        Integer studentExists = jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE student_id=?", Integer.class, studentId);
        if (studentExists == null || studentExists == 0)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Create the student in the student registry before completing admission details.");
        if (request.dateOfBirth().isAfter(request.admissionDate()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The admission date cannot be before the pupil's date of birth.");
        String upn = blankToNull(request.upn());
        if (upn != null) {
            Integer duplicateUpn = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM student_admission_details WHERE upn=? AND student_id<>?",
                    Integer.class, upn, studentId);
            if (duplicateUpn != null && duplicateUpn > 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "That UPN is already recorded for another pupil.");
        }
        for (ParentContact parent : request.parents()) {
            if (parent.normallyLivesWithPupil()) {
                if (parent.emergencyTelephone() == null || parent.emergencyTelephone().isBlank())
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add an emergency telephone number for each parent the pupil normally lives with.");
            }
        }

        Integer detailsExist = jdbc.queryForObject("SELECT COUNT(*) FROM student_admission_details WHERE student_id=?", Integer.class, studentId);
        String knownAs = blankToNull(request.knownAs());
        String previousSchoolName = blankToNull(request.previousSchoolName());
        String previousSchoolAddress = blankToNull(request.previousSchoolAddress());
        Map<String, String> oldValues = detailsExist != null && detailsExist > 0 ? currentSnapshot(studentId) : Map.of();
        Map<String, String> newValues = newSnapshot(request, knownAs, previousSchoolName, previousSchoolAddress, upn);
        boolean hasChanges = !oldValues.equals(newValues);
        if (detailsExist == null || detailsExist == 0) {
            jdbc.update("""
                    INSERT INTO student_admission_details
                        (student_id, known_as, legal_forename, middle_names, legal_surname,
                         preferred_surname, former_surname, upn, home_postcode, sex, date_of_birth,
                         admission_date, previous_school_name, previous_school_address, updated_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, studentId, knownAs, request.legalForename().trim(), blankToNull(request.middleNames()),
                    request.legalSurname().trim(), blankToNull(request.preferredSurname()), blankToNull(request.formerSurname()),
                    upn, blankToNull(request.homePostcode()), request.sex().trim(), request.dateOfBirth(), request.admissionDate(),
                    previousSchoolName, previousSchoolAddress, actor.getName());
            jdbc.update("UPDATE students SET address=? WHERE student_id=?", request.pupilAddress().trim(), studentId);
        } else {
            if (hasChanges) {
                if (request.changeReason() == null || request.changeReason().isBlank())
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a reason for changing a saved admission-register record.");
                jdbc.update("""
                        INSERT INTO admission_register_amendments (student_id, reason, changed_by)
                        VALUES (?, ?, ?)
                        """, studentId, request.changeReason().trim(), actor.getName());
                Long amendmentId = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                for (String field : newValues.keySet()) {
                    String before = oldValues.get(field);
                    String after = newValues.get(field);
                    if (!Objects.equals(before, after)) {
                        jdbc.update("""
                                INSERT INTO admission_register_amendment_values
                                    (amendment_id, field_name, previous_value, new_value)
                                VALUES (?, ?, ?, ?)
                                """, amendmentId, field, before, after);
                    }
                }
                jdbc.update("""
                        UPDATE student_admission_details SET known_as=?, legal_forename=?, middle_names=?,
                            legal_surname=?, preferred_surname=?, former_surname=?, upn=?, home_postcode=?,
                            sex=?, date_of_birth=?, admission_date=?, previous_school_name=?,
                            previous_school_address=?, updated_by=?
                        WHERE student_id=?
                        """, knownAs, request.legalForename().trim(), blankToNull(request.middleNames()),
                        request.legalSurname().trim(), blankToNull(request.preferredSurname()), blankToNull(request.formerSurname()),
                        upn, blankToNull(request.homePostcode()), request.sex().trim(), request.dateOfBirth(), request.admissionDate(),
                        previousSchoolName, previousSchoolAddress, actor.getName(), studentId);
                jdbc.update("UPDATE students SET address=? WHERE student_id=?", request.pupilAddress().trim(), studentId);
                jdbc.update("DELETE FROM student_parent_contacts WHERE student_id=?", studentId);
                insertParents(studentId, request.parents());
            }
        }
        if (detailsExist == null || detailsExist == 0) insertParents(studentId, request.parents());
        if (detailsExist == null || detailsExist == 0 || hasChanges) {
            jdbc.update("""
                    INSERT INTO audit_events (actor_username, action, resource_type, resource_id)
                    VALUES (?, ?, 'ADMISSION_REGISTER', ?)
                    """, actor.getName(), detailsExist == null || detailsExist == 0 ? "CREATE" : "UPDATE", studentId);
        }
        return get(studentId);
    }

    private Map<String, String> currentSnapshot(String studentId) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT s.address AS pupilAddress, d.known_as AS knownAs,
                       d.legal_forename AS legalForename, d.middle_names AS middleNames,
                       d.legal_surname AS legalSurname, d.preferred_surname AS preferredSurname,
                       d.former_surname AS formerSurname, d.upn,
                       d.home_postcode AS homePostcode, d.sex,
                       d.date_of_birth AS dateOfBirth, d.admission_date AS admissionDate,
                       d.previous_school_name AS previousSchoolName,
                       d.previous_school_address AS previousSchoolAddress
                FROM students s JOIN student_admission_details d ON d.student_id=s.student_id
                WHERE s.student_id=?
                """, studentId);
        Map<String, String> values = new LinkedHashMap<>();
        for (String field : List.of("pupilAddress", "knownAs", "legalForename", "middleNames", "legalSurname",
                "preferredSurname", "formerSurname", "upn", "homePostcode", "sex", "dateOfBirth",
                "admissionDate", "previousSchoolName", "previousSchoolAddress")) {
            Object value = row.get(field);
            values.put(field, value == null ? null : value.toString());
        }
        List<Map<String, Object>> parents = jdbc.queryForList("""
                SELECT full_name AS fullName, relationship_to_pupil AS relationship, address,
                       telephone, emergency_telephone AS emergencyTelephone,
                       normally_lives_with AS normallyLivesWithPupil
                FROM student_parent_contacts WHERE student_id=? ORDER BY id
                """, studentId);
        values.put("parents", json(parents));
        return values;
    }

    private Map<String, String> newSnapshot(AdmissionRequest request, String knownAs,
            String previousSchoolName, String previousSchoolAddress, String upn) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("pupilAddress", request.pupilAddress().trim());
        values.put("knownAs", knownAs);
        values.put("legalForename", request.legalForename().trim());
        values.put("middleNames", blankToNull(request.middleNames()));
        values.put("legalSurname", request.legalSurname().trim());
        values.put("preferredSurname", blankToNull(request.preferredSurname()));
        values.put("formerSurname", blankToNull(request.formerSurname()));
        values.put("upn", upn);
        values.put("homePostcode", blankToNull(request.homePostcode()));
        values.put("sex", request.sex().trim());
        values.put("dateOfBirth", request.dateOfBirth().toString());
        values.put("admissionDate", request.admissionDate().toString());
        values.put("previousSchoolName", previousSchoolName);
        values.put("previousSchoolAddress", previousSchoolAddress);
        List<Map<String, Object>> parents = request.parents().stream().map(parent -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("fullName", parent.fullName().trim());
            item.put("relationship", blankToNull(parent.relationship()));
            item.put("address", parent.address().trim());
            item.put("telephone", blankToNull(parent.telephone()));
            item.put("emergencyTelephone", blankToNull(parent.emergencyTelephone()));
            item.put("normallyLivesWithPupil", parent.normallyLivesWithPupil());
            return item;
        }).toList();
        values.put("parents", json(parents));
        return values;
    }

    private void insertParents(String studentId, List<ParentContact> parents) {
        for (ParentContact parent : parents) {
            jdbc.update("""
                    INSERT INTO student_parent_contacts
                        (student_id, full_name, relationship_to_pupil, address, telephone,
                         emergency_telephone, normally_lives_with)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, studentId, parent.fullName().trim(), blankToNull(parent.relationship()),
                    parent.address().trim(), blankToNull(parent.telephone()), blankToNull(parent.emergencyTelephone()),
                    parent.normallyLivesWithPupil());
        }
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (JsonProcessingException ex) { throw new IllegalStateException("Could not record admission-register change history.", ex); }
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}
