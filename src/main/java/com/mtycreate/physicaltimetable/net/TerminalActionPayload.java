package com.mtycreate.physicaltimetable.net;

import com.mtycreate.physicaltimetable.PhysicalTimetable;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端：界面上的一个操作。
 */
public record TerminalActionPayload(BlockPos pos, byte action, int index, String text, int value)
		implements CustomPacketPayload {

	public static final byte SET_RUNNING = 0;
	public static final byte ADD_STOP = 1;
	public static final byte REMOVE_STOP = 2;
	public static final byte MOVE_UP = 3;
	public static final byte MOVE_DOWN = 4;
	public static final byte SET_DWELL = 5;
	public static final byte RENAME_STOP = 6;
	public static final byte SET_CRUISE = 7;
	public static final byte TOGGLE_CYCLIC = 8;
	public static final byte SET_DIRECTION = 9;
	public static final byte REQUEST_SYNC = 10;
	public static final byte CLEAR_STOPS = 11;
	public static final byte SET_TRACTION = 12;
	public static final byte TOGGLE_STEER_PHASE = 13;
	public static final byte TOGGLE_WIRE_MODE = 14;

	public static final Type<TerminalActionPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath(PhysicalTimetable.MODID, "terminal_action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, TerminalActionPayload> STREAM_CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeBlockPos(payload.pos());
				buf.writeByte(payload.action());
				buf.writeVarInt(payload.index());
				buf.writeUtf(payload.text() == null ? "" : payload.text(), 64);
				buf.writeVarInt(payload.value());
			},
			buf -> new TerminalActionPayload(buf.readBlockPos(), buf.readByte(), buf.readVarInt(), buf.readUtf(64),
					buf.readVarInt()));

	public static TerminalActionPayload of(BlockPos pos, byte action) {
		return new TerminalActionPayload(pos, action, 0, "", 0);
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
