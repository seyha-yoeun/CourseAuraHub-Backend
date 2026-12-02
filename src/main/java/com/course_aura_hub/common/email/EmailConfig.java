package com.course_aura_hub.common.email;

import com.course_aura_hub.common.email.outbox.config.EmailOutboxProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

@Configuration
@EnableConfigurationProperties({AppMailProperties.class, EmailOutboxProperties.class})
public class EmailConfig {

    /** The provider the outbox delivers through; callers send with {@link EmailSender}. */
    @Bean
    public EmailTransport emailTransport(AppMailProperties properties, ObjectProvider<JavaMailSender> mailSender) {
        JavaMailSender javaMailSender = mailSender.getIfAvailable();
        if (!properties.enabled() || javaMailSender == null) {
            return new DisabledEmailSender();
        }
        return new SmtpEmailSender(javaMailSender, properties);
    }
}
