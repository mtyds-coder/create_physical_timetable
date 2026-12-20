package com.mtycreate.physicaltimetable.wire;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;

/**
 * DriveByWire（线缆控制）桥接。
 *
 * <p>DriveByWire 提供一张按「源方块 → 频道 → 多个 sink 面」组织的信号网络：
 * <ul>
 *   <li>{@code WireNetworkManager.trySetSignalAt(level, sourcePos, channel, value)} —— 设置源信号</li>
 *   <li>{@code WireNetworkManager.get(level).clearSourceSignals(level, sourcePos)} —— 清掉该源的全部频道</li>
 * </ul>
 * 另外它对 {@code ServerLevel.getSignal} 做了全局混入，所以任何在服务端读红石的代码
 * （包括 SimuRail 转向架的 {@code getControlStrength}）都会自动看到线缆里的信号。
 *
 * <p>本类只在 {@code drivebywire} 存在时才会被真正加载：所有入口都先判断 {@link #available()}，
 * 没装时不会解析到 WireNetworkManager 这个类，不会 NoClassDefFoundError。
 */
public final class DriveByWireBridge {

	/** 动力频道：接到航空学「模拟传动器」(simulated:analog_transmission)。 */
	public static final String POWER_CHANNEL = "动力";
	/** 刹车频道：接到 SimuRail 物理转向架顶面（controlMode = BRAKING）。 */
	public static final String BRAKE_CHANNEL = "刹车";

	private static final boolean AVAILABLE = ModList.get()
			.isLoaded("drivebywire");

	private DriveByWireBridge() {}

	public static boolean available() {
		return AVAILABLE;
	}

	/** 设置源点某个频道的信号（0..15）。没有 sink 时等同于移除。 */
	public static void setSignal(Level level, BlockPos source, String channel, int value) {
		if (!AVAILABLE) {
			return;
		}
		edn.stratodonut.drivebywire.wire.WireNetworkManager.trySetSignalAt(level, source, channel,
				Math.max(0, Math.min(15, value)));
	}

	/** 清掉这个源点的全部线缆信号（停车 / 释放时用）。 */
	public static void clear(Level level, BlockPos source) {
		if (!AVAILABLE) {
			return;
		}
		edn.stratodonut.drivebywire.wire.WireNetworkManager.get(level)
				.clearSourceSignals(level, source);
	}
}
