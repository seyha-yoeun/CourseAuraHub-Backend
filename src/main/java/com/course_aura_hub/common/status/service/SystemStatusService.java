package com.course_aura_hub.common.status.service;

import com.course_aura_hub.common.status.dto.SystemStatusDtos;

/** A quick look at the app's health for admins: dependencies, circuit breakers, the email outbox and jobs. */
public interface SystemStatusService {

    SystemStatusDtos.SystemStatus check();
}
