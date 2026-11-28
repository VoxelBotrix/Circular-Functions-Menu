package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.action.ActionOutcome;
import dev.voxelbotrix.cfm.action.MenuAction;
import dev.voxelbotrix.cfm.logging.CfmLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.Objects;

public final class CommandAction implements MenuAction {
    private static final int NOTICE_SUCCESS_COLOR = 0xFF86EFAC;

    private final String command;
    private final boolean clipboard;
    private final boolean chat;

    public CommandAction(String command, boolean clipboard, boolean chat) {
        this.command = Objects.requireNonNull(command, "command").trim();
        this.clipboard = clipboard;
        this.chat = chat;
    }

    public String command() {
        return command;
    }

    public boolean clipboard() {
        return clipboard;
    }

    public boolean chat() {
        return chat;
    }

    public static String normalizeServerCommand(String rawCommand) {
        String trimmed = rawCommand.trim();
        if (trimmed.startsWith("//")) {
            return trimmed.substring(1);
        }
        return trimmed.replaceFirst("^/+", "");
    }

    @Override
    public ActionOutcome execute(String traceId) {
        if (command.isBlank()) {
            CfmLog.LOGGER.warn(
                "event=action.command.unavailable trace_id={} module=action class=CommandAction method=execute error_code=CFM_COMMAND_EMPTY outcome=unavailable",
                traceId
            );
            return ActionOutcome.UNAVAILABLE;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft == null ? null : minecraft.player;
        if (player == null) {
            CfmLog.LOGGER.warn(
                "event=action.command.unavailable trace_id={} module=action class=CommandAction method=execute error_code=CFM_PLAYER_UNAVAILABLE outcome=unavailable",
                traceId
            );
            return ActionOutcome.UNAVAILABLE;
        }

        String resolved = command.replace("@p", player.getName().getString());
        if (clipboard) {
            minecraft.keyboardHandler.setClipboard(resolved);
            player.displayClientMessage(
                Component.translatable("cfm.feedback.command_copied").withColor(NOTICE_SUCCESS_COLOR),
                true
            );
            CfmLog.LOGGER.debug(
                "event=action.command.copied trace_id={} module=action class=CommandAction method=execute status=success",
                traceId
            );
            return ActionOutcome.SUCCESS;
        }
        if (player.connection == null) {
            CfmLog.LOGGER.warn(
                "event=action.command.unavailable trace_id={} module=action class=CommandAction method=execute error_code=CFM_CONNECTION_UNAVAILABLE outcome=unavailable",
                traceId
            );
            return ActionOutcome.UNAVAILABLE;
        }
        if (chat) {
            player.connection.sendChat(resolved);
            CfmLog.LOGGER.debug(
                "event=action.command.chat_sent trace_id={} module=action class=CommandAction method=execute status=success",
                traceId
            );
            return ActionOutcome.SUCCESS;
        }

        String serverCommand = normalizeServerCommand(resolved);
        if (serverCommand.isBlank()) {
            CfmLog.LOGGER.warn(
                "event=action.command.unavailable trace_id={} module=action class=CommandAction method=execute error_code=CFM_COMMAND_EMPTY outcome=unavailable",
                traceId
            );
            return ActionOutcome.UNAVAILABLE;
        }
        player.connection.sendCommand(serverCommand);
        CfmLog.LOGGER.debug(
            "event=action.command.sent trace_id={} module=action class=CommandAction method=execute status=success",
            traceId
        );
        return ActionOutcome.SUCCESS;
    }
}
