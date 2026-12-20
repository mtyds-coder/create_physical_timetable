package com.mtycreate.physicaltimetable.client;

import java.util.ArrayList;
import java.util.List;

import com.mtycreate.physicaltimetable.net.TerminalActionPayload;
import com.mtycreate.physicaltimetable.net.TerminalDataPayload;
import com.mtycreate.physicaltimetable.timetable.StopEntry;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 调度终端界面。左上角是运行状态，中间是停靠点列表，底部是新增停靠点，
 * 右侧是开车 / 循环 / 方向 / 巡航速度。
 */
public class TerminalScreen extends Screen {

	private static final int WIDTH = 360;
	private static final int HEIGHT = 236;
	private static final int ROW_HEIGHT = 19;
	private static final int MAX_ROWS = 7;

	private final BlockPos pos;
	private final List<StopEntry> stops;
	private boolean running;
	private boolean cyclic;
	private int currentIndex;
	private String status;
	private float speed;
	private float distance;
	private float cruiseKmh;
	private byte directionMode;
	private boolean hasSchedule;
	private boolean steerInverted;
	private boolean wireMode;

	private EditBox nameBox;
	private EditBox dwellBox;

	public TerminalScreen(TerminalDataPayload payload) {
		super(Component.translatable("block.create_physical_timetable.dispatch_terminal"));
		this.pos = payload.pos();
		this.stops = new ArrayList<>(payload.stops());
		this.running = payload.running();
		this.cyclic = payload.cyclic();
		this.currentIndex = payload.currentIndex();
		this.status = payload.status();
		this.speed = payload.speed();
		this.distance = payload.distance();
		this.cruiseKmh = payload.cruiseKmh();
		this.directionMode = payload.directionMode();
		this.hasSchedule = payload.hasSchedule();
		this.steerInverted = payload.steerInverted();
		this.wireMode = payload.wireMode();
	}

	public void update(TerminalDataPayload payload) {
		stops.clear();
		stops.addAll(payload.stops());
		running = payload.running();
		cyclic = payload.cyclic();
		currentIndex = payload.currentIndex();
		status = payload.status();
		speed = payload.speed();
		distance = payload.distance();
		cruiseKmh = payload.cruiseKmh();
		directionMode = payload.directionMode();
		hasSchedule = payload.hasSchedule();
		steerInverted = payload.steerInverted();
		wireMode = payload.wireMode();
		rebuild();
	}

	@Override
	protected void init() {
		int left = (width - WIDTH) / 2;
		int top = (height - HEIGHT) / 2;
		nameBox = new EditBox(font, left + 14, top + HEIGHT - 34, 118, 16, Component.literal("站名"));
		nameBox.setMaxLength(StopEntry.MAX_NAME_LENGTH);
		nameBox.setHint(Component.literal("站名"));
		dwellBox = new EditBox(font, left + 138, top + HEIGHT - 34, 34, 16, Component.literal("秒"));
		dwellBox.setMaxLength(4);
		dwellBox.setValue("10");
		addRenderableWidget(nameBox);
		addRenderableWidget(dwellBox);
		rebuild();
	}

	private void rebuild() {
		clearWidgets();
		addRenderableWidget(nameBox);
		addRenderableWidget(dwellBox);
		int left = (width - WIDTH) / 2;
		int top = (height - HEIGHT) / 2;

		// 右侧控制
		int cx = left + 268;
		int cy = top + 30;
		addRenderableWidget(Button.builder(Component.literal(running ? "停车" : "开车"), b -> {
			send(TerminalActionPayload.SET_RUNNING, 0, "", running ? 0 : 1);
		})
				.bounds(cx, cy, 78, 18)
				.build());
		addRenderableWidget(Button.builder(Component.literal(cyclic ? "循环：开" : "循环：关"), b -> {
			send(TerminalActionPayload.TOGGLE_CYCLIC, 0, "", 0);
		})
				.bounds(cx, cy + 22, 78, 18)
				.build());
		addRenderableWidget(Button.builder(Component.literal(dirLabel()), b -> {
			byte next = (byte) (directionMode == 0 ? 1 : directionMode == 1 ? -1 : 0);
			send(TerminalActionPayload.SET_DIRECTION, 0, "", next);
		})
				.bounds(cx, cy + 44, 78, 18)
				.build());
		addRenderableWidget(Button.builder(Component.literal("-"), b -> {
			send(TerminalActionPayload.SET_CRUISE, 0, "", Math.round(cruiseKmh) - 5);
		})
				.bounds(cx, cy + 66, 20, 18)
				.build());
		addRenderableWidget(Button.builder(Component.literal("+"), b -> {
			send(TerminalActionPayload.SET_CRUISE, 0, "", Math.round(cruiseKmh) + 5);
		})
				.bounds(cx + 58, cy + 66, 20, 18)
				.build());
		addRenderableWidget(Button.builder(Component.literal(steerInverted ? "道岔相：反" : "道岔相：正"), b -> {
			send(TerminalActionPayload.TOGGLE_STEER_PHASE, 0, "", 0);
		})
				.bounds(cx, cy + 88, 78, 18)
				.build());
		addRenderableWidget(Button.builder(Component.literal(wireMode ? "控制：线缆" : "控制：直接"), b -> {
			send(TerminalActionPayload.TOGGLE_WIRE_MODE, 0, "", 0);
		})
				.bounds(cx, cy + 110, 78, 18)
				.build());

		addRenderableWidget(Button.builder(Component.literal("添加停靠点"), b -> {
			String station = nameBox.getValue()
					.trim();
			int seconds;
			try {
				seconds = Integer.parseInt(dwellBox.getValue()
						.trim());
			} catch (NumberFormatException e) {
				seconds = 10;
			}
			if (!station.isEmpty()) {
				send(TerminalActionPayload.ADD_STOP, 0, station, Math.max(1, seconds));
				nameBox.setValue("");
			}
		})
				.bounds(left + 180, top + HEIGHT - 34, 74, 16)
				.build());
		addRenderableWidget(Button.builder(Component.literal("清空"), b -> {
			send(TerminalActionPayload.CLEAR_STOPS, 0, "", 0);
		})
				.bounds(left + 258, top + HEIGHT - 34, 44, 16)
				.build());

		// 每个停靠点一行
		int rows = Math.min(stops.size(), MAX_ROWS);
		for (int i = 0; i < rows; i++) {
			final int index = i;
			int rowY = top + 26 + i * ROW_HEIGHT;
			addRenderableWidget(Button.builder(Component.literal("-"), b -> {
				send(TerminalActionPayload.SET_DWELL, index, "", Math.max(1, stops.get(index).dwellTicks / 20 - 5));
			})
					.bounds(left + 176, rowY, 14, 14)
					.build());
			addRenderableWidget(Button.builder(Component.literal("+"), b -> {
				send(TerminalActionPayload.SET_DWELL, index, "", stops.get(index).dwellTicks / 20 + 5);
			})
					.bounds(left + 192, rowY, 14, 14)
					.build());
			addRenderableWidget(Button.builder(Component.literal("↑"), b -> {
				send(TerminalActionPayload.MOVE_UP, index, "", 0);
			})
					.bounds(left + 212, rowY, 14, 14)
					.build());
			addRenderableWidget(Button.builder(Component.literal("↓"), b -> {
				send(TerminalActionPayload.MOVE_DOWN, index, "", 0);
			})
					.bounds(left + 228, rowY, 14, 14)
					.build());
			addRenderableWidget(Button.builder(Component.literal("×"), b -> {
				send(TerminalActionPayload.REMOVE_STOP, index, "", 0);
			})
					.bounds(left + 244, rowY, 14, 14)
					.build());
		}
	}

	private String dirLabel() {
		return directionMode == 0 ? "方向：自动" : directionMode > 0 ? "方向：正向" : "方向：反向";
	}

	private void send(byte action, int index, String text, int value) {
		PacketDistributor.sendToServer(new TerminalActionPayload(pos, action, index, text, value));
	}

	/**
	 * 重写背景绘制：原版 {@code Screen.renderBackground} 会调用
	 * {@code renderBlurredBackground} 把整个游戏画面高斯模糊掉，
	 * 那就是「界面背景发糊」的来源。这里改成只压暗，不模糊。
	 */
	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(0, 0, this.width, this.height, 0x9A0A0A0A);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		renderBackground(graphics, mouseX, mouseY, partialTick);		int left = (width - WIDTH) / 2;
		int top = (height - HEIGHT) / 2;
		// 面板改成接近不透明：半透明底色会让下面的文字看起来发虚
		graphics.fill(left, top, left + WIDTH, top + HEIGHT, 0xF0141414);
		graphics.fill(left, top, left + WIDTH, top + 20, 0xFF2E2A22);
		graphics.fill(left, top + 20, left + WIDTH, top + 21, 0xFFE8C97A);
		graphics.drawCenteredString(font, Component.literal("列车调度终端"), width / 2, top + 6, 0xFFE8C97A);

		int textX = left + 14;
		// 带阴影绘制（最后一个参数 true）：原版按钮的文字就是这样画的，比无阴影清楚得多
		graphics.drawString(font, Component.literal("状态：" + status), textX, top + 26, 0xFFFFFFFF, true);
		double kmh = speed * 72.0;
		String speedLine = String.format("速度 %.1f km/h   目标距离 %.1f 格   巡航 %.0f km/h", kmh, distance,
				cruiseKmh);
		graphics.drawString(font, Component.literal(speedLine), textX, top + 38, 0xFFDAE6F2, true);
		String sourceLine = hasSchedule ? "时刻表来源：车内列车时刻表" : "时刻表来源：内置列表";
		graphics.drawString(font, Component.literal(sourceLine), textX, top + 50, 0xFFADB9C4, true);

		graphics.drawString(font, Component.literal("停靠点"), textX, top + 66, 0xFFE8C97A, true);
		if (stops.isEmpty()) {
			graphics.drawString(font, Component.literal("（还没有停靠点）"), textX + 46, top + 66, 0xFFB0B0B0, true);
		}

		int rows = Math.min(stops.size(), MAX_ROWS);
		for (int i = 0; i < rows; i++) {
			StopEntry stop = stops.get(i);
			int rowY = top + 28 + i * ROW_HEIGHT;
			boolean current = running && i == currentIndex;
			int color = current ? 0xFF8CF08C : 0xFFF0F0F0;
			String prefix = current ? "▶ " : "  ";
			graphics.drawString(font, Component.literal(prefix + (i + 1) + ". " + stop.station), textX, rowY + 3, color,
					true);
			graphics.drawString(font, Component.literal((stop.dwellTicks / 20) + "s"), left + 156, rowY + 3,
					0xFFD0D0D0, true);
		}
		if (stops.size() > MAX_ROWS) {
			graphics.drawString(font, Component.literal("… 还有 " + (stops.size() - MAX_ROWS) + " 个"),
					textX, top + 28 + MAX_ROWS * ROW_HEIGHT, 0xFFB0B0B0, true);
		}

		super.render(graphics, mouseX, mouseY, partialTick);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
