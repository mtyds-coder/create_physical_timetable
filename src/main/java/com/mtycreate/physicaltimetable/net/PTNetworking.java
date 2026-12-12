package com.mtycreate.physicaltimetable.net;

import com.mtycreate.physicaltimetable.blockentity.DispatchTerminalBlockEntity;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class PTNetworking {

	private PTNetworking() {}

	public static void register(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar registrar = event.registrar("1");

		registrar.playToServer(TerminalActionPayload.TYPE, TerminalActionPayload.STREAM_CODEC,
				(payload, context) -> context.enqueueWork(() -> {
					if (!(context.player() instanceof ServerPlayer player)) {
						return;
					}
					Level level = player.level();
					if (level.getBlockEntity(payload.pos()) instanceof DispatchTerminalBlockEntity terminal) {
						terminal.applyAction(player, payload);
					}
				}));

		registrar.playToClient(TerminalDataPayload.TYPE, TerminalDataPayload.STREAM_CODEC,
				(payload, context) -> context.enqueueWork(() -> {
					// 客户端专用类只在 CLIENT 环境里被解析，专用服务端不会加载到 Screen。
					if (FMLEnvironment.dist.isClient()) {
						com.mtycreate.physicaltimetable.client.ClientPayloadHandler.handle(payload);
					}
				}));
	}

	public static void sendData(ServerPlayer player, DispatchTerminalBlockEntity terminal, boolean open) {
		PacketDistributor.sendToPlayer(player, terminal.buildDataPayload(open));
	}
}
