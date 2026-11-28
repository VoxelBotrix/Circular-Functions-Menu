package dev.voxelbotrix.cfm.menu;

import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CfmNoticeTest {
    @Test
    void classifiesInfoGameplayAndErrorNotices() {
        assertEquals(CfmNotice.Category.INFO, CfmNotice.classify("CFM_COMMAND_COPIED"));

        for (String gameplayCode : List.of(
            "CFM_ITEM_ON_COOLDOWN",
            "CFM_ITEM_NOT_IN_INVENTORY",
            "CFM_ITEM_UNREGISTERED",
            "CFM_KEYBIND_NOT_FOUND",
            "CFM_COMMAND_EMPTY",
            "CFM_CATEGORY_MISSING",
            "CFM_ACTION_UNAVAILABLE",
            "CFM_ACTION_CATALOG_UNAVAILABLE"
        )) {
            assertEquals(CfmNotice.Category.GAMEPLAY, CfmNotice.classify(gameplayCode), "Expected GAMEPLAY for " + gameplayCode);
        }

        for (String errorCode : List.of(
            "CFM_SAVE_FAILED",
            "CFM_PROFILE_SAVE_FAILED",
            "CFM_PROFILE_LOAD_FAILED",
            "CFM_PROFILE_DELETE_FAILED",
            "CFM_ACTION_EXECUTION_FAILED",
            "CFM_UNEXPECTED_SOMETHING"
        )) {
            assertEquals(CfmNotice.Category.ERROR, CfmNotice.classify(errorCode), "Expected ERROR for " + errorCode);
        }
    }

    @Test
    void gameplayAndInfoNoticesNeverExposeRawErrorCodesOrTraceIds() {
        String traceId = "cfm-ee3fa7d0-293";

        CfmNotice.FormattedNotice cooldown = CfmNotice.format("CFM_ITEM_ON_COOLDOWN", traceId);
        assertEquals(CfmNotice.Category.GAMEPLAY, cooldown.category());
        assertEquals(CfmTheme.TEXT_WARN & 0xFFFFFF, cooldown.message().getStyle().getColor().getValue());
        TranslatableContents cooldownContents = assertInstanceOf(TranslatableContents.class, cooldown.message().getContents());
        assertEquals("cfm.notice.gameplay.item_cooldown", cooldownContents.getKey());
        assertEquals(0, cooldownContents.getArgs().length);
        assertFalse(cooldown.message().toString().contains("CFM_ITEM_ON_COOLDOWN"));
        assertFalse(cooldown.message().toString().contains(traceId));

        CfmNotice.FormattedNotice copied = CfmNotice.format("CFM_COMMAND_COPIED", traceId);
        assertEquals(CfmNotice.Category.INFO, copied.category());
        assertEquals(CfmTheme.TEXT_SUCCESS & 0xFFFFFF, copied.message().getStyle().getColor().getValue());
        TranslatableContents copiedContents = assertInstanceOf(TranslatableContents.class, copied.message().getContents());
        assertEquals("cfm.feedback.command_copied", copiedContents.getKey());
        assertFalse(copied.message().toString().contains(traceId));
    }

    @Test
    void systemErrorsIncludeErrorCodeAndTraceIdForDiagnostics() {
        String traceId = "cfm-78cf4f2b-c28";

        CfmNotice.FormattedNotice saveError = CfmNotice.format("CFM_SAVE_FAILED", traceId);
        assertEquals(CfmNotice.Category.ERROR, saveError.category());
        assertEquals(CfmTheme.TEXT_ERROR & 0xFFFFFF, saveError.message().getStyle().getColor().getValue());
        TranslatableContents contents = assertInstanceOf(TranslatableContents.class, saveError.message().getContents());
        assertEquals("cfm.notice.error_format", contents.getKey());
        assertEquals(3, contents.getArgs().length);
        assertEquals("CFM_SAVE_FAILED", contents.getArgs()[1]);
        assertEquals(traceId, contents.getArgs()[2]);

        CfmNotice.FormattedNotice noTrace = CfmNotice.format("CFM_SAVE_FAILED", "");
        TranslatableContents noTraceContents = assertInstanceOf(TranslatableContents.class, noTrace.message().getContents());
        assertEquals("cfm.notice.error_format_no_trace", noTraceContents.getKey());
        assertEquals(2, noTraceContents.getArgs().length);
        assertEquals("CFM_SAVE_FAILED", noTraceContents.getArgs()[1]);
        assertTrue(noTraceContents.getArgs()[0].toString().contains("cfm.notice.error.save_failed"));
    }
}
