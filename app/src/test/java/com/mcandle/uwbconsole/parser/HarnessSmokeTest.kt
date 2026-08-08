package com.mcandle.uwbconsole.parser

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// T002 검증용: JUnit5 + kotest 배선 확인. T101 에서 파서 32 케이스로 대체·보강된다.
class HarnessSmokeTest {
    @Test
    fun `junit5 platform and kotest assertions are wired`() {
        (1 + 1) shouldBe 2
    }
}
