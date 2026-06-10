package com.autoreplay.tool.tools;

import com.autoreplay.tool.spi.ToolProvider;
import com.autoreplay.tool.spi.ToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import jakarta.mail.*;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 邮件发送 Tool（SMTP）。
 */
@Component
public class EmailSendTool implements ToolProvider {

    private static final Logger log = LoggerFactory.getLogger(EmailSendTool.class);

    private final String smtpHost;
    private final int smtpPort;
    private final String smtpUser;
    private final String smtpPassword;

    public EmailSendTool(
            @Value("${app.mail.host}") String smtpHost,
            @Value("${app.mail.port:587}") int smtpPort,
            @Value("${app.mail.username}") String smtpUser,
            @Value("${app.mail.password}") String smtpPassword) {
        this.smtpHost = smtpHost;
        this.smtpPort = smtpPort;
        this.smtpUser = smtpUser;
        this.smtpPassword = smtpPassword;
    }

    @Override
    public String name() { return "send_email"; }

    @Override
    public String description() {
        return "发送邮件通知。用于向指定邮箱发送审批提醒、工单更新等。";
    }

    @Override
    public Map<String, Object> parameterSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "to", Map.of("type", "string", "description", "收件人邮箱"),
                        "subject", Map.of("type", "string", "description", "邮件主题"),
                        "body", Map.of("type", "string", "description", "邮件正文")
                ),
                "required", List.of("to", "subject", "body")
        );
    }

    @Override
    public ToolResult execute(Map<String, Object> params) {
        long start = System.currentTimeMillis();

        String to = (String) params.get("to");
        String subject = (String) params.get("subject");
        String body = (String) params.get("body");

        if (smtpHost == null || smtpHost.isEmpty()) {
            log.info("Email send mocked: to={}, subject={}", to, subject);
            return ToolResult.ok("邮件已发送（Mock）: " + to,
                    System.currentTimeMillis() - start);
        }

        try {
            Properties props = new Properties();
            props.put("mail.smtp.host", smtpHost);
            props.put("mail.smtp.port", smtpPort);
            props.put("mail.smtp.auth", "true");
            props.put("mail.smtp.starttls.enable", "true");

            Session session = Session.getInstance(props, new Authenticator() {
                @Override
                protected PasswordAuthentication getPasswordAuthentication() {
                    return new PasswordAuthentication(smtpUser, smtpPassword);
                }
            });

            Message message = new MimeMessage(session);
            message.setFrom(new InternetAddress(smtpUser));
            message.setRecipients(Message.RecipientType.TO,
                    InternetAddress.parse(to));
            message.setSubject(subject);
            message.setText(body);
            Transport.send(message);

            log.info("Email sent to: {}", to);
            return ToolResult.ok("邮件已发送至: " + to,
                    System.currentTimeMillis() - start);

        } catch (MessagingException e) {
            log.error("Failed to send email", e);
            return ToolResult.fail("邮件发送失败: " + e.getMessage(),
                    System.currentTimeMillis() - start);
        }
    }

    @Override
    public String category() { return "communication"; }
}
