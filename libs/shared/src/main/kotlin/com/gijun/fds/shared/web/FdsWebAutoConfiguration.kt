package com.gijun.fds.shared.web

import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication
import org.springframework.context.annotation.Import

/** WebFlux 서비스에 [GlobalExceptionHandler]를 등록한다. 서비스의 컴포넌트 스캔 범위(`com.gijun.fds.<svc>`) 밖이라 자동 설정으로 넣는다. */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@Import(GlobalExceptionHandler::class)
class FdsWebAutoConfiguration
