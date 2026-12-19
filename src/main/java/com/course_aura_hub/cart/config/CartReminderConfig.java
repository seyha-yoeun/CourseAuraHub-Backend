package com.course_aura_hub.cart.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CartReminderProperties.class)
public class CartReminderConfig {
}
