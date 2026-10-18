// 순수 Kotlin: 서비스 예외 카테고리(DomainException)와 ErrorCode.
// domain 모듈이 shared 없이 서비스 예외를 상속하려고 shared 에서 분리했다. 어떤 라이브러리에도 의존하지 않는다.
plugins {
    id("fds.kotlin")
    id("fds.testing")
    `java-library`
}
