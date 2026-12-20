package com.mtycreate.physicaltimetable.blockentity;

import java.util.ArrayList;
import java.util.List;

import org.joml.Quaterniondc;
import org.joml.Vector3d;

import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import com.crystaelix.simurail.content.track_switch.TrackSwitchBlockEntity;
import com.mtycreate.physicaltimetable.PTBlockEntities;
import com.mtycreate.physicaltimetable.drive.ScheduleDriven;
import com.mtycreate.physicaltimetable.net.PTNetworking;
import com.mtycreate.physicaltimetable.net.TerminalActionPayload;
import com.mtycreate.physicaltimetable.net.TerminalDataPayload;
import com.mtycreate.physicaltimetable.timetable.CreateFilters;
import com.mtycreate.physicaltimetable.timetable.JunctionRouter;
import com.mtycreate.physicaltimetable.timetable.TrackPathfinder;
import com.mtycreate.physicaltimetable.timetable.StopEntry;
import com.mtycreate.physicaltimetable.wire.DriveByWireBridge;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleItem;
import com.simibubi.create.content.trains.schedule.condition.ScheduleWaitCondition;
import com.simibubi.create.content.trains.schedule.condition.TimedWaitCondition;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.StationBlockEntity;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * 列车调度终端：装在物理载具（Sable 子世界）上，接管同一子世界里所有 SimuRail 物理转向架，
 * 让它按照时刻表一站一站地跑。
 *
 * <p>控制链路：本终端每 tick 算出「目标速度 + 刹车 + 牵引」，写进转向架的
 * {@link ScheduleDriven}，再由两个 Mixin 分别顶掉 {@code getSpeed()} 与 {@code getBrakeStrength()}。
 * 物理求解、脱轨、车轮打滑这些全部还是 SimuRail 原本那套，我们只当「司机」。
 */
public class DispatchTerminalBlockEntity extends BlockEntity {

	public static final int MAX_STOPS = 16;
	/** 扫描车站的半径（格）。 */
	public static final double STATION_RANGE = 72;
	/** 制动减速度，单位 格/tick²。 */
	public static final double DECEL = 0.012;
	/** 认为「到站」的水平距离（格）。 */
	public static final double ARRIVE_RADIUS = 2.5;
	/** 认为「停稳」的速度（格/tick）。 */
	public static final double ARRIVE_SPEED = 0.035;
	/** 1 格/tick = 72 km/h。 */
	public static final double BLOCKS_PER_TICK_PER_KMH = 1.0 / 72.0;
	private static final int DEFAULT_DWELL_TICKS = 20 * 10;

	private final List<StopEntry> stops = new ArrayList<>();
	private ItemStack scheduleItem = ItemStack.EMPTY;
	private boolean running;
	private boolean cyclic = true;
	private int currentIndex;
	private int dwellRemaining;
	private float cruiseKmh = 40;
	/** 0 = 自动判断方向，1 = 强制正向，-1 = 强制反向。 */
	private byte directionMode;
	private float traction = 1f;
	/** 道岔相：SIMURAIL 的 LEFT/RIGHT 与转向架 trackLat 是否同相，离线无法确定，留个开关。 */
	private boolean steerInverted;
	/**
	 * 控制方式：true = 线缆模式（把目标写成 DriveByWire 的「动力」「刹车」两路红石），
	 * false = 直接接管转向架（改 getSpeed / getBrakeStrength 等）。
	 */
	private boolean wireMode = true;

	// ---- 线缆模式运行时状态（不存档） ----
	/** 上一次下发的动力档位（-1 = 还没下发过）。 */
	private int wirePowerSignal = -1;
	private int wireBrakeSignal = -1;
	/** 反推出来的「模拟传动器输入端 RPM」（无符号）。 */
	private float wireRpmInput = 0f;
	/** 线缆模式下的倒车标志（用应力倍率取负实现）。 */
	private boolean wireReverse = false;

	// ---- 运行时状态（不存档） ----
	private String status = "待命";
	private float measuredSpeed;
	private float distanceToTarget = -1;
	private int direction = 1;
	private List<PhysicsBogeyBlockEntity> bogeys = List.of();
	private int bogeyTimer;
	private List<StationBlockEntity> stations = List.of();
	private int stationTimer;
	private int awayTicks;
	private int poweredBogeys;
	/** 道岔寻路状态。 */
	private List<TrackSwitchBlockEntity> switches = List.of();
	private int switchTimer;
	private JunctionRouter.Decision junction = JunctionRouter.Decision.none();
	private int junctionTimer;
	private float currentSteer;
	/** A* 路径（列车 → 车站的节点序列），每 40 tick 重算。 */
	private TrackPathfinder.Result path = TrackPathfinder.Result.empty();
	private int pathTimer;

	public DispatchTerminalBlockEntity(BlockPos pos, BlockState state) {
		super(PTBlockEntities.DISPATCH_TERMINAL.get(), pos, state);
	}

	// ------------------------------------------------------------------ tick

	public void serverTick() {
		if (level == null || level.isClientSide()) {
			return;
		}

		SubLevel subLevel = Sable.HELPER.getContaining(level, worldPosition);
		if (!(subLevel instanceof ServerSubLevel serverSubLevel) || serverSubLevel.isRemoved()) {
			releaseAll();
			status = "未安装在物理载具上";
			return;
		}

		if (--bogeyTimer <= 0) {
			collectBogeys(serverSubLevel);
			bogeyTimer = 10;
		}
		measuredSpeed = (float) serverSubLevel.latestLinearVelocity.length();

		if (bogeys.isEmpty()) {
			status = "同一物理载具上没有找到物理转向架";
			return;
		}
		if (poweredBogeys == 0) {
			releaseAll();
			status = "没有能出力的动力转向架（无动力转向架 / 应力为 0）";
			return;
		}

		List<StopEntry> table = currentTimetable();
		if (!running) {
			releaseAll();
			status = table.isEmpty() ? "待命（时刻表为空）" : "待命";
			return;
		}
		if (table.isEmpty()) {
			running = false;
			releaseAll();
			status = "时刻表为空";
			return;
		}
		if (currentIndex < 0 || currentIndex >= table.size()) {
			currentIndex = 0;
		}
		StopEntry entry = table.get(currentIndex);

		if (dwellRemaining > 0) {
			hold();
			status = "停靠 " + entry.station + "（" + (dwellRemaining / 20) + "s）";
			if (--dwellRemaining <= 0) {
				advance(table);
			}
			return;
		}

		if (--stationTimer <= 0) {
			collectStations();
			stationTimer = 20;
		}

		StationBlockEntity station = findStation(entry.station);
		Vec3 here = worldPosition(serverSubLevel);
		Vec3 target = station == null ? null : stationTrackCenter(station);
		distanceToTarget = target == null ? -1 : (float) here.distanceTo(target);

		if (target == null) {
			// 车站还没进入扫描范围：低速前进，等它进范围
			currentSteer = 0;
			command(0.25 * cruiseSpeed(), 0f);
			status = "前往 " + entry.station + "（" + (int) STATION_RANGE + " 格内没有同名车站）";
			return;
		}

		updateDirection(here, target);
		routeJunction(serverSubLevel, here, target);

		if (distanceToTarget <= ARRIVE_RADIUS && measuredSpeed <= ARRIVE_SPEED) {
			awayTicks = 0;
			dwellRemaining = Math.max(StopEntry.MIN_DWELL_TICKS, entry.dwellTicks);
			hold();
			status = "停靠 " + stationName(station);
			return;
		}

		// 越站 / 方向反了：距离在小范围内持续变大
		if (measuredSpeed > ARRIVE_SPEED && distanceToTarget > 0.5) {
			awayTicks = distanceToTarget > ARRIVE_RADIUS ? awayTicks + 1 : awayTicks;
		}
		if (awayTicks > 60 && distanceToTarget > ARRIVE_RADIUS * 2) {
			hold();
			status = "越站或方向相反，已停车（可改用强制方向）";
			return;
		}

		double desired = Math.min(cruiseSpeed(),
				Math.sqrt(2 * DECEL * Math.max(0, distanceToTarget - ARRIVE_RADIUS)));
		if (desired < 0.005) {
			desired = 0;
		}
		command(desired, desired <= 0 ? 1f : 0f);
		String junctionLine = junction.found()
				? String.format(" · 道岔:%s%s %.0f格", junction.label(), junction.fromPath() ? "(路径)" : "(方向)",
						junction.distance())
				: "";
		String wireLine = wireMode
				? String.format(" · 线缆 动力%d 刹车%d", Math.max(0, wirePowerSignal), Math.max(0, wireBrakeSignal))
				: "";
		status = String.format("前往 %s · 距离 %.1f 格 · 目标 %.0f km/h%s%s",
				entry.station, distanceToTarget, desired / BLOCKS_PER_TICK_PER_KMH / 20 * 20, junctionLine, wireLine);
	}

	/**
	 * 岔口选择：物理转向架在岔口按 steerValue 选边（0 直 / 负左 / 正右），
	 * 这里算出「往车站该走哪一支」并写进所有转向架。
	 */
	private void routeJunction(ServerSubLevel subLevel, Vec3 here, Vec3 target) {
		if (--switchTimer <= 0) {
			collectSwitches();
			switchTimer = 20;
		}
		if (pathTimer-- <= 0) {
			path = TrackPathfinder.find(level, here, target);
			pathTimer = 40;
		}
		if (--junctionTimer > 0) {
			return;
		}
		junctionTimer = 5;

		Vec3 travelDir = JunctionRouter.horizontalOf(subLevel.latestLinearVelocity);
		if (travelDir == null || measuredSpeed < 0.01) {
			// 停着的时候用「指向车站」当行进方向
			travelDir = target.subtract(here);
		}
		junction = JunctionRouter.evaluate(switches, here, travelDir, target, junction, path);
		float steer = junction.found() ? junction.steer() : 0f;
		currentSteer = steerInverted ? -steer : steer;
	}

	private void advance(List<StopEntry> table) {
		dwellRemaining = 0;
		pathTimer = 0;
		path = TrackPathfinder.Result.empty();
		currentIndex++;
		if (currentIndex >= table.size()) {
			if (cyclic) {
				currentIndex = 0;
			} else {
				currentIndex = table.size() - 1;
				running = false;
			}
		}
		awayTicks = 0;
		setChanged();
	}

	// --------------------------------------------------------------- 驱动指令

	private void command(double blocksPerTick, float brake) {
		if (wireMode) {
			commandWire(blocksPerTick, brake);
			return;
		}
		double target = Math.max(0, blocksPerTick);
		for (PhysicsBogeyBlockEntity bogey : bogeys) {
			if (!(bogey instanceof ScheduleDriven driven)) {
				continue;
			}
			float step = bogey.getFacing().getAxisDirection().getStep();
			float stressSign = Math.signum(bogey.getOptions().getStress());
			if (stressSign == 0) {
				stressSign = 1;
			}
			float sign = step * stressSign;
			// targetSpeed = rpm * 0.25 * step * stressSign  =>  rpm = 4 * 目标速度 / sign
			float rpm = (float) (4.0 * direction * target * sign);
			if (bogey.isUnpowered()) {
				rpm = 0;
			}
			driven.physicalTimetable$setDrive(true, rpm, brake, traction);
			driven.physicalTimetable$setSteer(currentSteer);
		}
	}

	// ------------------------------------------------------------- 线缆模式

	/**
	 * 线缆模式：不再改转向架的 {@code getSpeed()}，而是把目标速度换算成
	 * DriveByWire 的「动力」红石档位（驱动航空学「模拟传动器」），
	 * 把刹车换算成「刹车」红石档位（驱动转向架顶面 → controlMode=BRAKING）。
	 *
	 * <p>模拟传动器（simulated:analog_transmission）的比例是
	 * {@code 输出 = 输入 × 16/(15−s)}（信号越高越快，s=15 断开），
	 * 刹车则是 {@code getBrakeStrength = (信号/15)²}。
	 * 输入端 RPM 未知，所以用上一 tick 的实测转速按同一公式反推。
	 */
	private void commandWire(double blocksPerTick, float brake) {
		double target = Math.max(0, blocksPerTick);

		// 转向仍由终端直接接管（线缆只有动力/刹车两条频道）
		for (PhysicsBogeyBlockEntity bogey : bogeys) {
			if (bogey instanceof ScheduleDriven driven) {
				driven.physicalTimetable$setSteer(currentSteer);
			}
		}
		if (!DriveByWireBridge.available()) {
			return;
		}

		PhysicsBogeyBlockEntity reference = null;
		for (PhysicsBogeyBlockEntity bogey : bogeys) {
			if (!bogey.isUnpowered() && bogey.getOptions().getStress() != 0) {
				reference = bogey;
				break;
			}
		}
		if (reference == null) {
			return;
		}

		float step = reference.getFacing().getAxisDirection().getStep();
		float stressSign = Math.signum(reference.getOptions().getStress());
		if (stressSign == 0) {
			stressSign = 1;
		}
		float k = step * stressSign;

		float net = reference.getSpeed();               // 动力网络 RPM（线缆模式下没有覆写）
		int applied = wirePowerSignal < 0 ? 0 : wirePowerSignal;
		float observed = Math.abs(net);

		// 用「输出 = 输入 × 16/(15−s)」反推输入端转速
		if (applied <= 14 && observed > 0.02f) {
			wireRpmInput = observed * (15 - applied) / 16f;
		}

		double desiredRpm = 4.0 * target;
		int power;
		if (desiredRpm < 0.02) {
			power = 15;                             // 目标 0：断开动力
		} else if (wireRpmInput < 0.01f) {
			power = 0;                              // 还没标定：先给最低档
		} else {
			double ideal = 15.0 - 16.0 * wireRpmInput / desiredRpm;
			if (ideal > 14.0) {
				power = 15;                         // 比最低档还慢：断电，改用刹车
			} else {
				power = (int) Math.round(Math.max(0, Math.min(14, ideal)));
			}
		}

		// 倒车：把应力倍率取负（线缆改不了转速符号）
		if (observed > 0.02f) {
			float naturalSign = Math.signum(net * k);
			wireReverse = naturalSign * direction < 0;
		}
		for (PhysicsBogeyBlockEntity bogey : bogeys) {
			if (bogey instanceof ScheduleDriven driven) {
				driven.physicalTimetable$setReverse(wireReverse);
			}
		}

		// 刹车：控制强度会被平方，这里先开方
		int brakeSignal = (int) Math.round(15.0 * Math.sqrt(Math.max(0, Math.min(1, brake))));

		// 目标速度低于传动器最低档时断电，用刹车把速度压回曲线
		if (power == 15 && desiredRpm >= 0.02 && measuredSpeed > target + 0.01) {
			double overspeed = measuredSpeed - target;
			double frac = Math.max(0.15, Math.min(1.0, overspeed / 0.25));
			brakeSignal = Math.max(brakeSignal, (int) Math.round(15.0 * Math.sqrt(frac)));
		}

		DriveByWireBridge.setSignal(level, worldPosition, DriveByWireBridge.POWER_CHANNEL, power);
		DriveByWireBridge.setSignal(level, worldPosition, DriveByWireBridge.BRAKE_CHANNEL, brakeSignal);
		wirePowerSignal = power;
		wireBrakeSignal = brakeSignal;
	}

	private void clearWireOutput() {
		if (wirePowerSignal >= 0 || wireBrakeSignal >= 0) {
			DriveByWireBridge.clear(level, worldPosition);
		}
		wirePowerSignal = -1;
		wireBrakeSignal = -1;
		wireRpmInput = 0f;
		wireReverse = false;
	}

	private void hold() {
		command(0, 1f);
	}

	private void releaseAll() {
		for (PhysicsBogeyBlockEntity bogey : bogeys) {
			if (bogey instanceof ScheduleDriven driven) {
				driven.physicalTimetable$release();
			}
		}
		clearWireOutput();
		distanceToTarget = -1;
		awayTicks = 0;
	}

	private void updateDirection(Vec3 here, Vec3 target) {
		if (directionMode != 0) {
			direction = directionMode;
			return;
		}
		if (bogeys.isEmpty()) {
			return;
		}
		Vec3 toTarget = target.subtract(here);
		if (toTarget.lengthSqr() < 1e-4) {
			return;
		}
		toTarget = toTarget.normalize();
		PhysicsBogeyBlockEntity reference = bogeys.get(0);
		SubLevel subLevel = Sable.HELPER.getContaining(level, worldPosition);
		if (subLevel == null) {
			return;
		}
		Direction facing = reference.getFacing();
		int step = facing.getAxisDirection()
				.getStep();
		Vector3d local = new Vector3d(
				facing.getAxis() == Direction.Axis.X ? step : 0,
				0,
				facing.getAxis() == Direction.Axis.Z ? step : 0);
		Quaterniondc orientation = subLevel.logicalPose()
				.orientation();
		Vector3d world = orientation.transform(new Vector3d(local));
		double dot = world.x * toTarget.x + world.y * toTarget.y + world.z * toTarget.z;
		if (Math.abs(dot) > 0.15) {
			direction = dot >= 0 ? 1 : -1;
		}
	}

	// ------------------------------------------------------------- 世界坐标

	private Vec3 worldPosition(ServerSubLevel subLevel) {
		Pose3d pose = subLevel.logicalPose();
		Vector3d local = new Vector3d(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
		pose.transformPosition(local);
		return new Vec3(local.x, local.y, local.z);
	}

	private Vec3 stationTrackCenter(StationBlockEntity station) {
		BlockPos trackPos = station.edgePoint == null ? null : station.edgePoint.getGlobalPosition();
		return trackPos == null ? Vec3.atCenterOf(station.getBlockPos()) : Vec3.atCenterOf(trackPos);
	}

	private String stationName(StationBlockEntity station) {
		if (station.edgePoint != null && station.edgePoint.getEdgePoint() != null) {
			String name = station.edgePoint.getEdgePoint().name;
			if (name != null && !name.isBlank()) {
				return name;
			}
		}
		return "";
	}

	// ------------------------------------------------------------- 收集目标

	private void collectBogeys(ServerSubLevel subLevel) {
		List<PhysicsBogeyBlockEntity> found = new ArrayList<>();
		int powered = 0;
		for (Object actor : subLevel.getPlot().getBlockEntityActors()) {
			if (actor instanceof PhysicsBogeyBlockEntity bogey && !bogey.isRemoved()) {
				found.add(bogey);
				if (!bogey.isUnpowered() && bogey.getOptions()
						.getStress() != 0) {
					powered++;
				}
			}
		}
		bogeys = found;
		poweredBogeys = powered;
	}

	/** 收集附近的道岔方块，供道岔寻路使用。 */
	private void collectSwitches() {
		List<TrackSwitchBlockEntity> found = new ArrayList<>();
		int radius = 3;
		int cx = worldPosition.getX() >> 4;
		int cz = worldPosition.getZ() >> 4;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
					if (blockEntity instanceof TrackSwitchBlockEntity trackSwitch) {
						found.add(trackSwitch);
					}
				}
			}
		}
		switches = found;
	}

	private void collectStations() {		List<StationBlockEntity> found = new ArrayList<>();
		LevelChunk chunk = null;
		int radius = (int) Math.ceil(STATION_RANGE / 16.0);
		int cx = worldPosition.getX() >> 4;
		int cz = worldPosition.getZ() >> 4;
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				chunk = level.getChunkSource().getChunkNow(cx + dx, cz + dz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
					if (blockEntity instanceof StationBlockEntity station) {
						found.add(station);
					}
				}
			}
		}
		stations = found;
	}

	private StationBlockEntity findStation(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		Vec3 here = Vec3.atCenterOf(worldPosition);
		StationBlockEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (StationBlockEntity station : stations) {
			if (!matches(station, name)) {
				continue;
			}
			double distance = here.distanceToSqr(stationTrackCenter(station));
			if (distance < bestDistance) {
				bestDistance = distance;
				best = station;
			}
		}
		return best;
	}

	private boolean matches(StationBlockEntity station, String name) {
		String stationName = stationName(station);
		if (stationName.isBlank()) {
			return false;
		}
		String wanted = name.trim();
		if (stationName.equalsIgnoreCase(wanted)) {
			return true;
		}
		return CreateFilters.matches(stationName, wanted);
	}

	// ------------------------------------------------------------- 时刻表

	private List<StopEntry> currentTimetable() {
		if (!scheduleItem.isEmpty()) {
			List<StopEntry> parsed = parseSchedule();
			if (!parsed.isEmpty()) {
				return parsed;
			}
		}
		return stops;
	}

	private List<StopEntry> parseSchedule() {
		List<StopEntry> parsed = new ArrayList<>();
		if (!(scheduleItem.getItem() instanceof ScheduleItem) || level == null) {
			return parsed;
		}
		Schedule schedule;
		try {
			schedule = ScheduleItem.getSchedule(level.registryAccess(), scheduleItem);
		} catch (Exception e) {
			return parsed;
		}
		if (schedule == null || schedule.entries == null) {
			return parsed;
		}
		for (ScheduleEntry scheduleEntry : schedule.entries) {
			if (!(scheduleEntry.instruction instanceof DestinationInstruction destination)) {
				continue;
			}
			String name = StopEntry.sanitize(destination.getFilter());
			if (name.isEmpty()) {
				continue;
			}
			int dwell = DEFAULT_DWELL_TICKS;
			if (scheduleEntry.conditions != null) {
				for (List<ScheduleWaitCondition> group : scheduleEntry.conditions) {
					for (ScheduleWaitCondition condition : group) {
						if (condition instanceof TimedWaitCondition timed) {
							dwell = Math.max(dwell, timed.totalWaitTicks());
						}
					}
				}
			}
			parsed.add(new StopEntry(name, dwell));
		}
		return parsed;
	}

	// ------------------------------------------------------------- 外部接口

	public List<StopEntry> getStops() {
		return stops;
	}

	public ItemStack getScheduleItem() {
		return scheduleItem;
	}

	public void setScheduleItem(ItemStack stack) {
		scheduleItem = stack == null ? ItemStack.EMPTY : stack.copyWithCount(1);
		stationTimer = 0;
		setChanged();
	}

	public ItemStack extractScheduleItem() {
		ItemStack out = scheduleItem;
		scheduleItem = ItemStack.EMPTY;
		setChanged();
		return out;
	}

	public boolean isRunning() {
		return running;
	}

	public void setRunning(boolean running) {
		this.running = running;
		if (!running) {
			releaseAll();
			dwellRemaining = 0;
		}
		awayTicks = 0;
		setChanged();
	}

	public boolean isCyclic() {
		return cyclic;
	}

	public void setCyclic(boolean cyclic) {
		this.cyclic = cyclic;
		setChanged();
	}

	public int getCurrentIndex() {
		return currentIndex;
	}

	public float getCruiseKmh() {
		return cruiseKmh;
	}

	public void setCruiseKmh(float kmh) {
		this.cruiseKmh = Math.max(5, Math.min(200, kmh));
		setChanged();
	}

	public byte getDirectionMode() {
		return directionMode;
	}

	public void setDirectionMode(byte mode) {
		this.directionMode = (byte) (mode < 0 ? -1 : mode > 0 ? 1 : 0);
		setChanged();
	}

	public float getTraction() {
		return traction;
	}

	public boolean isSteerInverted() {
		return steerInverted;
	}

	public void setSteerInverted(boolean inverted) {
		this.steerInverted = inverted;
		setChanged();
	}

	public boolean isWireMode() {
		return wireMode;
	}

	public void setWireMode(boolean wire) {
		if (this.wireMode == wire) {
			return;
		}
		this.wireMode = wire;
		releaseAll();          // 切换方式前先松开旧的控制（直接接管的 RPM / 线缆信号）
		setChanged();
	}

	public void setTraction(float traction) {
		this.traction = Math.max(0.1f, Math.min(1f, traction));
		setChanged();
	}

	public String getStatusLine() {
		return status;
	}

	public float getMeasuredSpeed() {
		return measuredSpeed;
	}

	public float getDistanceToTarget() {
		return distanceToTarget;
	}

	public int getDwellRemaining() {
		return dwellRemaining;
	}

	public void addStop(String station, int dwellTicks) {
		String name = StopEntry.sanitize(station);
		if (name.isEmpty() || stops.size() >= MAX_STOPS) {
			return;
		}
		stops.add(new StopEntry(name, dwellTicks));
		setChanged();
	}

	public void removeStop(int index) {
		if (index < 0 || index >= stops.size()) {
			return;
		}
		stops.remove(index);
		if (currentIndex >= stops.size()) {
			currentIndex = 0;
		}
		setChanged();
	}

	public void moveStop(int index, int delta) {
		int target = index + delta;
		if (index < 0 || index >= stops.size() || target < 0 || target >= stops.size()) {
			return;
		}
		StopEntry entry = stops.remove(index);
		stops.add(target, entry);
		setChanged();
	}

	public void setStopDwell(int index, int dwellTicks) {
		if (index < 0 || index >= stops.size()) {
			return;
		}
		stops.get(index).dwellTicks = StopEntry.clampDwell(dwellTicks);
		setChanged();
	}

	public void renameStop(int index, String station) {
		if (index < 0 || index >= stops.size()) {
			return;
		}
		String name = StopEntry.sanitize(station);
		if (name.isEmpty()) {
			return;
		}
		stops.get(index).station = name;
		setChanged();
	}

	public void clearStops() {
		stops.clear();
		currentIndex = 0;
		running = false;
		releaseAll();
		setChanged();
	}

	public double cruiseSpeed() {
		return cruiseKmh * BLOCKS_PER_TICK_PER_KMH;
	}

	// ------------------------------------------------------------- 界面通信

	public void openFor(Player player) {
		if (player instanceof ServerPlayer serverPlayer) {
			PTNetworking.sendData(serverPlayer, this, true);
		}
	}

	public TerminalDataPayload buildDataPayload(boolean open) {
		List<StopEntry> view = currentTimetable();
		List<StopEntry> copy = new ArrayList<>(view.size());
		for (StopEntry entry : view) {
			copy.add(entry.copy());
		}
		return new TerminalDataPayload(worldPosition, open, running, cyclic, currentIndex, status, measuredSpeed,
				distanceToTarget, cruiseKmh, directionMode, !scheduleItem.isEmpty(), steerInverted, wireMode, copy);
	}

	public void applyAction(ServerPlayer player, TerminalActionPayload payload) {
		switch (payload.action()) {
			case TerminalActionPayload.SET_RUNNING -> setRunning(payload.value() != 0);
			case TerminalActionPayload.ADD_STOP -> addStop(payload.text(), payload.value() * 20);
			case TerminalActionPayload.REMOVE_STOP -> removeStop(payload.index());
			case TerminalActionPayload.MOVE_UP -> moveStop(payload.index(), -1);
			case TerminalActionPayload.MOVE_DOWN -> moveStop(payload.index(), 1);
			case TerminalActionPayload.SET_DWELL -> setStopDwell(payload.index(), payload.value() * 20);
			case TerminalActionPayload.RENAME_STOP -> renameStop(payload.index(), payload.text());
			case TerminalActionPayload.SET_CRUISE -> setCruiseKmh(payload.value());
			case TerminalActionPayload.TOGGLE_CYCLIC -> setCyclic(!cyclic);
			case TerminalActionPayload.SET_DIRECTION -> setDirectionMode((byte) payload.value());
			case TerminalActionPayload.CLEAR_STOPS -> clearStops();
			case TerminalActionPayload.SET_TRACTION -> setTraction(payload.value() / 100f);
			case TerminalActionPayload.TOGGLE_STEER_PHASE -> setSteerInverted(!steerInverted);
			case TerminalActionPayload.TOGGLE_WIRE_MODE -> setWireMode(!wireMode);
			default -> {
			}
		}
		PTNetworking.sendData(player, this, false);
	}

	// ----------------------------------------------------------------- NBT

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		ListTag stopList = new ListTag();
		for (StopEntry entry : stops) {
			stopList.add(entry.save());
		}
		tag.put("Stops", stopList);
		if (!scheduleItem.isEmpty()) {
			tag.put("ScheduleItem", scheduleItem.save(registries));
		}
		tag.putBoolean("Running", running);
		tag.putBoolean("Cyclic", cyclic);
		tag.putInt("CurrentIndex", currentIndex);
		tag.putFloat("CruiseKmh", cruiseKmh);
		tag.putByte("DirectionMode", directionMode);
		tag.putFloat("Traction", traction);
		tag.putBoolean("SteerInverted", steerInverted);
		tag.putBoolean("WireMode", wireMode);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		stops.clear();
		ListTag stopList = tag.getList("Stops", Tag.TAG_COMPOUND);
		for (int i = 0; i < stopList.size() && stops.size() < MAX_STOPS; i++) {
			stops.add(StopEntry.load(stopList.getCompound(i)));
		}
		scheduleItem = tag.contains("ScheduleItem")
				? ItemStack.parseOptional(registries, tag.getCompound("ScheduleItem"))
				: ItemStack.EMPTY;
		running = tag.getBoolean("Running");
		cyclic = tag.getBoolean("Cyclic");
		currentIndex = tag.getInt("CurrentIndex");
		cruiseKmh = tag.contains("CruiseKmh") ? tag.getFloat("CruiseKmh") : 40;
		directionMode = tag.getByte("DirectionMode");
		traction = tag.contains("Traction") ? tag.getFloat("Traction") : 1f;
		steerInverted = tag.getBoolean("SteerInverted");
		wireMode = !tag.contains("WireMode") || tag.getBoolean("WireMode");
	}

	@Override
	public void setRemoved() {
		releaseAll();
		super.setRemoved();
	}

	public Component displayName() {
		return Component.translatable("block.create_physical_timetable.dispatch_terminal");
	}
}
