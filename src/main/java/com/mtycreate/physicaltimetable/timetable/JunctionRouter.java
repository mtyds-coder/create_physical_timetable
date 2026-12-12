package com.mtycreate.physicaltimetable.timetable;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector3d;

import com.crystaelix.simurail.content.track_switch.TrackSwitch;
import com.crystaelix.simurail.content.track_switch.TrackSwitchBlockEntity;
import com.crystaelix.simurail.content.track_switch.TrackSwitchState;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * 道岔寻路。
 *
 * <p>物理转向架在岔口是按 {@code steerValue} 选边的
 * （{@code PhysicsBogeyAxle}：0 直行 / &lt; 0 左支 / &gt; 0 右支），
 * 而不是看道岔方块的状态。所以流程是：
 *
 * <ol>
 *   <li>在车头前方找最近的一个「活跃」道岔；</li>
 *   <li>逐个试探它的出口（直 / 左 / 右），读出每个出口的节点坐标；</li>
 *   <li><b>优先</b>选「该出口出现在 A* 路径里」的那一支（{@link TrackPathfinder}）；</li>
 *   <li>路径不可用时退化为「出口方向 vs 目标方向」的夹角比较；</li>
 *   <li>把结果翻译成 steer，并顺手把道岔方块摆到同一支。</li>
 * </ol>
 */
public final class JunctionRouter {

	/** 认为「在车头前方」的最小方向余弦。 */
	private static final double AHEAD_COS = 0.2;
	/** 认为「在本线上」的最大横向偏移（格）。 */
	private static final double MAX_LATERAL = 8;
	/** 只考虑这么远以内的道岔。 */
	private static final double MAX_DISTANCE = 40;
	/** 这么近就不再试探出口（避免车轮压过时抖动闸口）。 */
	private static final double PROBE_MIN_DISTANCE = 12;

	private JunctionRouter() {}

	/** 一次道岔判定的结果。 */
	public record Decision(BlockPos switchPos, double distance, byte steer, String label, boolean decidedNow,
			boolean fromPath) {

		public static Decision none() {
			return new Decision(null, 0, (byte) 0, "无", false, false);
		}

		public boolean found() {
			return switchPos != null;
		}
	}

	/**
	 * @param switches  附近的道岔方块（终端缓存）
	 * @param here      车的世界坐标
	 * @param travelDir 行进方向
	 * @param target    目标车站的轨道锚点
	 * @param cached    上一次判定（近距离时复用，避免拨闸口抖动）
	 * @param path      A* 路径（可为空，空则退化为贪心方向）
	 */
	public static Decision evaluate(List<TrackSwitchBlockEntity> switches, Vec3 here, Vec3 travelDir, Vec3 target,
			Decision cached, TrackPathfinder.Result path) {
		Vec3 travel = horizontal(travelDir);
		if (travel == null || switches.isEmpty()) {
			return Decision.none();
		}

		TrackSwitchBlockEntity nearest = null;
		double nearestDistance = Double.MAX_VALUE;
		for (TrackSwitchBlockEntity blockEntity : switches) {
			TrackSwitch trackSwitch = trackSwitchOf(blockEntity);
			if (trackSwitch == null || !trackSwitch.isActive()) {
				continue;
			}
			Vec3 switchPos = Vec3.atCenterOf(blockEntity.getBlockPos());
			Vec3 toSwitch = switchPos.subtract(here);
			double distance = toSwitch.length();
			if (distance < 1.0 || distance > MAX_DISTANCE) {
				continue;
			}
			Vec3 horiz = horizontal(toSwitch);
			if (horiz == null || horiz.dot(travel) < AHEAD_COS) {
				continue;
			}
			double lateral = Math.abs(toSwitch.x * travel.z - toSwitch.z * travel.x);
			if (lateral > MAX_LATERAL) {
				continue;
			}
			if (distance < nearestDistance) {
				nearestDistance = distance;
				nearest = blockEntity;
			}
		}

		if (nearest == null) {
			return Decision.none();
		}

		// 已经贴近道岔：沿用上次判定，别反复拨闸口
		if (nearestDistance <= PROBE_MIN_DISTANCE && cached != null && cached.found()
				&& nearest.getBlockPos()
						.equals(cached.switchPos())) {
			return new Decision(cached.switchPos(), nearestDistance, cached.steer(), cached.label(), false,
					cached.fromPath());
		}

		Decision decided = decide(nearest, target, path);
		if (!decided.found()) {
			return new Decision(nearest.getBlockPos(), nearestDistance, (byte) 0, "直行", false, false);
		}
		return new Decision(nearest.getBlockPos(), nearestDistance, decided.steer(), decided.label(), true,
				decided.fromPath());
	}

	private record Candidate(TrackSwitchState state, TrackNodeLocation exit, Vec3 direction) {}

	private static Decision decide(TrackSwitchBlockEntity blockEntity, Vec3 target, TrackPathfinder.Result path) {
		TrackSwitch trackSwitch = trackSwitchOf(blockEntity);
		if (trackSwitch == null) {
			return Decision.none();
		}
		Vec3 switchPos = Vec3.atCenterOf(blockEntity.getBlockPos());
		TrackSwitchState original = blockEntity.getState();

		List<Candidate> candidates = new ArrayList<>(3);
		TrackSwitchState chosen = null;
		try {
			for (TrackSwitchState state : new TrackSwitchState[] { TrackSwitchState.STRAIGHT,
					TrackSwitchState.LEFT, TrackSwitchState.RIGHT }) {
				if (!hasExit(blockEntity, state)) {
					continue;
				}
				trackSwitch.trySetState(state);
				TrackNodeLocation exit = trackSwitch.getCurrentExit();
				if (exit == null) {
					continue;
				}
				Vec3 dir = horizontal(exit.getLocation()
						.subtract(switchPos));
				candidates.add(new Candidate(state, exit, dir));
			}

			// 1) 优先：路径里出现的那一支
			if (path != null && path.found()) {
				Candidate onPath = null;
				int matches = 0;
				for (Candidate candidate : candidates) {
					if (path.contains(candidate.exit())) {
						onPath = candidate;
						matches++;
					}
				}
				// 多个出口都命中（相邻节点重叠）时退回方向判定
				if (onPath != null && matches == 1) {
					chosen = onPath.state();
				}
			}

			// 2) 退化：出口方向与「指向车站」夹角最小
			if (chosen == null && target != null) {
				Vec3 targetDir = horizontal(target.subtract(switchPos));
				if (targetDir != null) {
					double bestScore = -Double.MAX_VALUE;
					for (Candidate candidate : candidates) {
						if (candidate.direction() == null) {
							continue;
						}
						double score = candidate.direction()
								.dot(targetDir);
						if (score > bestScore) {
							bestScore = score;
							chosen = candidate.state();
						}
					}
				}
			}
		} finally {
			trackSwitch.trySetState(chosen != null ? chosen : original);
		}

		if (chosen == null) {
			return Decision.none();
		}

		boolean fromPath = false;
		if (path != null && path.found()) {
			for (Candidate candidate : candidates) {
				if (candidate.state() == chosen && path.contains(candidate.exit())) {
					fromPath = true;
					break;
				}
			}
		}

		byte steer = switch (chosen) {
			case LEFT -> (byte) -1;
			case RIGHT -> (byte) 1;
			default -> (byte) 0;
		};
		return new Decision(blockEntity.getBlockPos(), 0, steer, label(chosen), true, fromPath);
	}

	private static boolean hasExit(TrackSwitchBlockEntity blockEntity, TrackSwitchState state) {
		return switch (state) {
			case STRAIGHT -> blockEntity.hasStraightExit();
			case LEFT -> blockEntity.hasLeftExit();
			case RIGHT -> blockEntity.hasRightExit();
		};
	}

	public static String label(TrackSwitchState state) {
		return switch (state) {
			case STRAIGHT -> "直行";
			case LEFT -> "左转";
			case RIGHT -> "右转";
		};
	}

	private static TrackSwitch trackSwitchOf(TrackSwitchBlockEntity blockEntity) {
		try {
			return blockEntity.getTrackSwitch();
		} catch (Exception e) {
			return null;
		}
	}

	private static Vec3 horizontal(Vec3 vector) {
		if (vector == null) {
			return null;
		}
		Vec3 flat = new Vec3(vector.x, 0, vector.z);
		return flat.lengthSqr() < 1e-6 ? null : flat.normalize();
	}

	/** 供终端把转向架速度向量水平化后使用。 */
	public static Vec3 horizontalOf(Vector3d vector) {
		return horizontal(new Vec3(vector.x, vector.y, vector.z));
	}
}
