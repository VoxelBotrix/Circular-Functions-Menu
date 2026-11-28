package dev.voxelbotrix.cfm.action.builtin;

import dev.voxelbotrix.cfm.action.BuiltinActionIds;
import dev.voxelbotrix.cfm.logging.TraceIds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record UseInventoryItemPayload(int slot, String traceId) implements CustomPacketPayload {
    public static final Identifier CHANNEL = Identifier.fromNamespaceAndPath(BuiltinActionIds.MOD_ID, "packet_use_item");
    public static final CustomPacketPayload.Type<UseInventoryItemPayload> TYPE = new CustomPacketPayload.Type<>(CHANNEL);
    public static final int MAX_TRACE_ID_LENGTH = 64;
    public static final StreamCodec<FriendlyByteBuf, UseInventoryItemPayload> STREAM_CODEC =
        StreamCodec.ofMember(UseInventoryItemPayload::encode, UseInventoryItemPayload::decode);

    public UseInventoryItemPayload {
        traceId = sanitizeTraceId(traceId);
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeInt(slot);
        buffer.writeUtf(traceId, MAX_TRACE_ID_LENGTH);
    }

    public static UseInventoryItemPayload decode(FriendlyByteBuf buffer) {
        int slot = buffer.readInt();
        String traceId = buffer.readUtf(MAX_TRACE_ID_LENGTH);
        return new UseInventoryItemPayload(slot, traceId);
    }

    public String resolveTraceId() {
        return traceId.isBlank() ? TraceIds.newTraceId() : traceId;
    }

    public static String sanitizeTraceId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        StringBuilder cleaned = new StringBuilder(Math.min(raw.length(), MAX_TRACE_ID_LENGTH));
        for (int i = 0; i < raw.length() && cleaned.length() < MAX_TRACE_ID_LENGTH; i++) {
            char ch = raw.charAt(i);
            boolean allowed = (ch >= 'a' && ch <= 'z')
                || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9')
                || ch == '-' || ch == '_' || ch == '.';
            if (allowed) {
                cleaned.append(ch);
            }
        }
        return cleaned.toString();
    }
}
