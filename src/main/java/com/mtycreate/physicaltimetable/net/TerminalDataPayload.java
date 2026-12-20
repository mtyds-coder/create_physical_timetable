package com.mtycreate.physicaltimetable.net;

import java.util.ArrayList;
import java.util.List;

import com.mtycreate.physicaltimetable.PhysicalTimetable;
import com.mtycreate.physicaltimetable.timetable.StopEntry;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 客户端：终端界面需要的全部状态。
 *
 * @param open 是否顺带把界面打开（右键方块时为 true，界面已开着刷新状态时为 false）
 */
public record TerminalDataPayload(BlockPos pos, boolean open, boolean running, boolean cyclic, int currentIndex,
		String status, float speed, float distance, float cruiseKmh, byte directionMode, boolean hasSchedule,
		boolean steerInverted, boolean wireMode, List<StopEntry> stops) implements CustomPacketPayload {

	public static final Type<TerminalDataPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath(PhysicalTimetable.MODID, "terminal_data"));

	public static final StreamCodec<RegistryFriendlyByteBuf, TerminalDataPayload> STREAM_CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeBlockPos(payload.pos());
				buf.writeBoolean(payload.open());
				buf.writeBoolean(payload.running());
				buf.writeBoolean(payload.cyclic());
				buf.writeVarInt(payload.currentIndex());
				buf.writeUtf(payload.status(), 128);
				buf.writeFloat(payload.speed());
				buf.writeFloat(payload.distance());
				buf.writeFloat(payload.cruiseKmh());
				buf.writeByte(payload.directionMode());
				buf.writeBoolean(payload.hasSchedule());
				buf.writeBoolean(payload.steerInverted());
				buf.writeBoolean(payload.wireMode());
				buf.writeVarInt(payload.stops()
						.size());
				for (StopEntry stop : payload.stops()) {
					buf.writeUtf(stop.station, StopEntry.MAX_NAME_LENGTH);
					buf.writeVarInt(stop.dwellTicks);
				}
			},
			buf -> {
				BlockPos pos = buf.readBlockPos();
				boolean open = buf.readBoolean();
				boolean running = buf.readBoolean();
				boolean cyclic = buf.readBoolean();
				int currentIndex = buf.readVarInt();
				String status = buf.readUtf(128);
				float speed = buf.readFloat();
				float distance = buf.readFloat();
				float cruise = buf.readFloat();
				byte directionMode = buf.readByte();
				boolean hasSchedule = buf.readBoolean();
				boolean steerInverted = buf.readBoolean();
				boolean wireMode = buf.readBoolean();
				int size = buf.readVarInt();
				List<StopEntry> stops = new ArrayList<>(size);
				for (int i = 0; i < size; i++) {
					stops.add(new StopEntry(buf.readUtf(StopEntry.MAX_NAME_LENGTH), buf.readVarInt()));
				}
				return new TerminalDataPayload(pos, open, running, cyclic, currentIndex, status, speed, distance,
						cruise, directionMode, hasSchedule, steerInverted, wireMode, stops);
			});

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
