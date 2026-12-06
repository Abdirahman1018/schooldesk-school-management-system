package com.schooldesk.students;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record StudentRequest(
        @NotBlank @Size(max = 32) String studentId,
        @NotBlank @Size(max = 100) String studentName,
        @Size(max = 20) String gender,
        @Size(max = 255) String address,
        @Size(max = 30) String telephone,
        @Email @Size(max = 160) String email,
        @NotBlank @Size(max = 20) String grade,
        @Size(max = 30) String className,
        @NotBlank String status,
        @Size(max = 500) String statusChangeReason) {
    public StudentRequest {
        studentId = trim(studentId);
        studentName = trim(studentName);
        gender = trim(gender);
        address = trim(address);
        telephone = trim(telephone);
        email = trim(email);
        grade = trim(grade);
        className = blankToNull(className);
        status = trim(status);
        statusChangeReason = blankToNull(statusChangeReason);
    }

    private static String trim(String value) { return value == null ? null : value.trim(); }
    private static String blankToNull(String value) { String normalized = trim(value); return normalized == null || normalized.isEmpty() ? null : normalized; }
}
