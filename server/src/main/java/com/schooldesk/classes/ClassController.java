package com.schooldesk.classes;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/classes")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','VIEWER','TEACHER','CLASS_MANAGER')")
public class ClassController {
    private final JdbcTemplate jdbc;

    public ClassController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record ClassRequest(@NotBlank @Size(max=20) String grade,
            @NotBlank @Size(max=30) String className,
            @Size(max=40) String room,
            @Min(1) @Max(500) int capacity,
            @Size(max=120) String homeroomTeacher,
            boolean active) {
        public ClassRequest {
            grade = grade == null ? null : grade.trim();
            className = className == null ? null : className.trim();
            room = blankToNull(room);
            homeroomTeacher = blankToNull(homeroomTeacher);
        }
        private static String blankToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT c.id, c.grade, c.class_name AS className, c.room, c.capacity,
                       c.homeroom_teacher AS homeroomTeacher, c.active,
                       COUNT(s.student_id) AS studentCount,
                       COALESCE(SUM(s.status='Enrolled'),0) AS enrolledCount
                FROM school_classes c LEFT JOIN students s
                  ON s.grade=c.grade AND s.class_name=c.class_name
                GROUP BY c.id, c.grade, c.class_name, c.room, c.capacity, c.homeroom_teacher, c.active
                ORDER BY c.grade, c.class_name
                """);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String, Object> create(@Valid @RequestBody ClassRequest request, Authentication actor) {
        try {
            jdbc.update("INSERT INTO school_classes (grade,class_name,room,capacity,homeroom_teacher,active) VALUES (?,?,?,?,?,TRUE)",
                    request.grade(), request.className(), request.room(), request.capacity(), request.homeroomTeacher());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That class already exists in this grade.");
        }
        Long id = jdbc.queryForObject("SELECT id FROM school_classes WHERE grade=? AND class_name=?", Long.class, request.grade(), request.className());
        audit(actor, "CREATE", request.grade() + " / " + request.className());
        return find(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String, Object> update(@PathVariable long id, @Valid @RequestBody ClassRequest request, Authentication actor) {
        Map<String,Object> old;
        try { old=jdbc.queryForMap("SELECT grade,class_name AS className FROM school_classes WHERE id=? FOR UPDATE",id); }
        catch(org.springframework.dao.EmptyResultDataAccessException exception){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Class not found.");}
        String oldGrade=String.valueOf(old.get("grade"));
        String oldClass=String.valueOf(old.get("className"));
        Integer enrolled=jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE grade=? AND class_name=? AND status='Enrolled'",Integer.class,oldGrade,oldClass);
        boolean identityChanged=!oldGrade.equals(request.grade())||!oldClass.equals(request.className());
        if(identityChanged&&enrolled!=null&&enrolled>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Move enrolled students to another class before renaming or changing this class's grade.");
        if(!request.active()&&enrolled!=null&&enrolled>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Move enrolled students before closing a class.");
        Integer assigned=jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE grade=? AND class_name=?",Integer.class,oldGrade,oldClass);
        if(identityChanged&&assigned!=null&&assigned>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Reassign every student from this class before changing its grade or name.");
        if(enrolled!=null&&request.capacity()<enrolled) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Class capacity cannot be lower than its current enrolled student count.");
        try {
            jdbc.update("UPDATE school_classes SET grade=?,class_name=?,room=?,capacity=?,homeroom_teacher=?,active=? WHERE id=?",
                    request.grade(),request.className(),request.room(),request.capacity(),request.homeroomTeacher(),request.active(),id);
        } catch(DuplicateKeyException exception){throw new ResponseStatusException(HttpStatus.CONFLICT,"That class already exists in this grade.");}
        audit(actor,"UPDATE",request.grade()+" / "+request.className());
        return find(id);
    }

    private Map<String,Object> find(long id) {
        return jdbc.queryForMap("""
                SELECT c.id,c.grade,c.class_name AS className,c.room,c.capacity,
                  c.homeroom_teacher AS homeroomTeacher,c.active,
                  COUNT(s.student_id) AS studentCount,COALESCE(SUM(s.status='Enrolled'),0) AS enrolledCount
                FROM school_classes c LEFT JOIN students s ON s.grade=c.grade AND s.class_name=c.class_name
                WHERE c.id=? GROUP BY c.id,c.grade,c.class_name,c.room,c.capacity,c.homeroom_teacher,c.active
                """,id);
    }

    private void audit(Authentication actor,String action,String resourceId) {
        jdbc.update("INSERT INTO audit_events (actor_username,action,resource_type,resource_id) VALUES (?,?,'CLASS',?)",actor.getName(),action,resourceId);
    }
}
