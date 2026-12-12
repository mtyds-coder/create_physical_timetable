package com.mtycreate.physicaltimetable.client;

import com.mtycreate.physicaltimetable.net.TerminalDataPayload;

import net.minecraft.client.Minecraft;

/**
 * 只在客户端被引用（由 {@code PTNetworking} 在确认 dist 是 CLIENT 之后才调用）。
 */
public final class ClientPayloadHandler {

	private ClientPayloadHandler() {}

	public static void handle(TerminalDataPayload payload) {
		Minecraft minecraft = Minecraft.getInstance();
		if (payload.open()) {
			minecraft.setScreen(new TerminalScreen(payload));
			return;
		}
		if (minecraft.screen instanceof TerminalScreen screen) {
			screen.update(payload);
		}
	}
}
