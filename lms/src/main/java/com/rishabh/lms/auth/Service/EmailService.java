package com.rishabh.lms.auth.Service;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:noreply@edutrack.example.com}")
    private String fromAddress;

    private static final String OTP_SUBJECT = "EduTrack – Your password reset code";
    private static final int OTP_VALID_MINUTES = 10;

    public void sendOtpEmail(String toEmail, String otp) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(fromAddress);
            helper.setTo(toEmail);
            helper.setSubject(OTP_SUBJECT);
            helper.setText(buildOtpBody(otp), true);
            mailSender.send(message);
            log.info("OTP email sent to {}", toEmail);
        } catch (Exception e) {
            log.error("Failed to send OTP email to {}: {}", toEmail, e.getMessage(), e);
        }
    }

    private String buildOtpBody(String otp) {
        return """
            <p>You requested a password reset for your EduTrack account.</p>
            <p>Your verification code is: <strong>%s</strong></p>
            <p>This code is valid for %d minutes. Do not share it with anyone.</p>
            <p>If you didn't request this, you can ignore this email.</p>
            """.formatted(otp, OTP_VALID_MINUTES);
    }
}
