package org.jellyfin.androidtv.integration.mediocracy

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class AppVersionsTest : FunSpec({
	test("dev builds are older than the latest release") {
		AppVersions.isNewer("0.0.0-dev.1", "0.20.1") shouldBe true
		AppVersions.compare("v0.20.1", "0.20.1") shouldBe 0
		AppVersions.isNewer("0.20.1", "0.20.0") shouldBe false
		AppVersions.isNewer("0.19.12", "v0.20.1") shouldBe true
	}
})
