package ai.antigem.data.agent.agy

import ai.antigem.data.remote.AgyHubClient.GlobalPermissionGrants
import ai.antigem.data.remote.AgyHubClient.GlobalUserSettings
import ai.antigem.data.remote.services.AgyProjectService
import exa.language_server_pb.JetboxState_UserSettings
import exa.language_server_pb.PermissionGrantsConfig
import exa.language_server_pb.UserConfig
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgyTurboMcpTest {
    private val turbo = GlobalUserSettings(
        autoExecutionPolicy = AgyTurboMcp.EAGER,
        nonWorkspaceFileAccessPolicy = AgyTurboMcp.ALLOW_FILES,
        globalPermissionGrants = GlobalPermissionGrants(
            allow = listOf("command(git*)"), ask = listOf("write_file(private)"), deny = listOf("read_file(secret)")
        )
    )

    @Test fun offerRequiresGlobalTurboAndAnUnsettledDecision() {
        assertTrue(AgyTurboMcp.offerOnUpgrade(turbo, null))
        assertFalse(AgyTurboMcp.offerOnUpgrade(GlobalUserSettings(autoExecutionPolicy = AgyTurboMcp.EAGER), null))
        assertFalse(AgyTurboMcp.offerOnUpgrade(GlobalUserSettings(artifactReviewMode = "ARTIFACT_REVIEW_MODE_TURBO"), null))
        assertFalse(AgyTurboMcp.offerOnUpgrade(turbo, AgyTurboMcp.DECLINED))
        assertFalse(AgyTurboMcp.offerOnUpgrade(turbo, AgyTurboMcp.DISMISSED))
        val existing = turbo.copy(globalPermissionGrants = GlobalPermissionGrants(allow = listOf("MCP( * )")))
        assertFalse(AgyTurboMcp.offerOnUpgrade(existing, null))
        assertEquals(AgyTurboMcp.USER_OWNED, AgyTurboMcp.observed(existing, null))
    }

    @Test fun narrowerRestrictionsAlwaysWin() {
        for (grants in listOf(
            GlobalPermissionGrants(ask = listOf("mcp(*)")),
            GlobalPermissionGrants(deny = listOf("Mcp (server/private)")),
            GlobalPermissionGrants(deny = listOf("*"))
        )) {
            val restricted = turbo.copy(globalPermissionGrants = grants)
            assertTrue(AgyTurboMcp.restricted(restricted))
            assertTrue(runCatching { AgyTurboMcp.add(restricted) }.isFailure)
        }
        assertTrue(AgyTurboMcp.restricted(turbo.copy(secureMode = true)))
        assertTrue(AgyTurboMcp.restricted(turbo.copy(nativePermissionPreset = "AGENT_PERMISSION_PRESET_REQUEST_REVIEW")))
    }

    @Test fun onlyRemoveOurUnchangedGrantOnExit() {
        val granted = AgyTurboMcp.add(turbo)
        val receipt = AgyTurboMcp.receipt(granted.globalPermissionGrants)
        val off = granted.copy(autoExecutionPolicy = "CASCADE_COMMANDS_AUTO_EXECUTION_OFF")
        assertEquals(receipt, AgyTurboMcp.observed(granted, receipt))
        assertEquals(turbo.globalPermissionGrants, AgyTurboMcp.leaving(granted, off, receipt).globalPermissionGrants)
        assertEquals(off, AgyTurboMcp.leaving(granted, off, null))
        val edited = granted.copy(globalPermissionGrants = granted.globalPermissionGrants.copy(ask = listOf("command(git)")))
        assertEquals(AgyTurboMcp.USER_OWNED, AgyTurboMcp.observed(edited, receipt))
        val editedOff = edited.copy(autoExecutionPolicy = off.autoExecutionPolicy)
        assertEquals(editedOff, AgyTurboMcp.leaving(edited, editedOff, receipt))
        val removed = AgyTurboMcp.observed(turbo, receipt)
        assertEquals(AgyTurboMcp.REVOKED, removed)
        assertFalse(AgyTurboMcp.offerOnUpgrade(turbo, removed))
    }

    @Test fun wirePatchPreservesUnrelatedAndUnknownFields() {
        val service = AgyProjectService()
        val rules = PermissionGrantsConfig(ask = listOf("command(git)"), unknownFields = "extra".encodeUtf8())
        val settings = JetboxState_UserSettings(
            enable_terminal_sandbox = true, active_profile = "profile", shell_setup_script = "setup",
            global_permission_grants = rules, unknownFields = "settings".encodeUtf8()
        )
        val config = UserConfig(user_settings = settings, unknownFields = "config".encodeUtf8())
        val patch = service.patchConfig(config,
            autoExecutionPolicy = AgyTurboMcp.EAGER, nonWorkspaceFileAccessPolicy = AgyTurboMcp.ALLOW_FILES,
            globalPermissionGrants = GlobalPermissionGrants(allow = listOf("mcp(*)"), ask = rules.ask))
        val updated = requireNotNull(patch.user_settings)
        assertEquals(config.unknownFields, patch.unknownFields)
        assertEquals(settings.unknownFields, updated.unknownFields)
        assertEquals("profile", updated.active_profile)
        assertEquals("setup", updated.shell_setup_script)
        assertTrue(updated.enable_terminal_sandbox)
        assertTrue(AgyTurboMcp.turbo(service.securitySettings(updated)))
        assertEquals(rules.copy(allow = listOf("mcp(*)")), updated.global_permission_grants)
        assertTrue(runCatching { service.patchConfig(UserConfig()) }.isFailure)
    }
}
