package com.mtycreate.physicaltimetable.timetable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.TrackEdge;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackNode;
import com.simibubi.create.content.trains.graph.TrackNodeLocation;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 在 Create 的 {@link TrackGraph} 上做 A* 寻路，得到「列车 → 车站」的节点序列。
 *
 * <p>和 Create 自己的 {@code Navigation} 不同，这里**不需要 Train 对象**：
 * 只有 {@code locateNode} + {@code getConnectionsFrom} + {@code TrackEdge.getLength()}。
 * 拿到路径后，道岔寻路就不用再「按方向猜」了 —— 直接看路径的下一站是哪个出口。
 *
 * <p>性能：搜索上限 {@link #MAX_EXPAND} 次扩展，启发函数用两点直线距离（可采纳，
 * 因为轨道边长一定 ≥ 直线距离），所以一般几十次扩展就能收敛。
 */
public final class TrackPathfinder {

	/** 单次搜索最多扩展多少个节点（防大网络卡 tick）。 */
	private static final int MAX_EXPAND = 1200;

	private TrackPathfinder() {}

	public record Result(List<TrackNodeLocation> nodes, double length) {

		public static Result empty() {
			return new Result(List.of(), 0);
		}

		public boolean found() {
			return nodes.size() > 1;
		}

		/** 路径里是否包含这个节点（按坐标比较，忽略维度字段的差异）。 */
		public boolean contains(TrackNodeLocation location) {
			if (location == null) {
				return false;
			}
			for (TrackNodeLocation node : nodes) {
				if (node.equalsIgnoreDim(location)) {
					return true;
				}
			}
			return false;
		}
	}

	/**
	 * @param from 起点（列车世界坐标）
	 * @param to   终点（车站轨道锚点）
	 */
	public static Result find(Level level, Vec3 from, Vec3 to) {
		if (level == null) {
			return Result.empty();
		}
		TrackGraph graph = null;
		TrackNode start = null;
		for (TrackGraph candidate : Create.RAILWAYS.trackNetworks.values()) {
			TrackNode located = candidate.locateNode(level, from);
			if (located != null) {
				graph = candidate;
				start = located;
				break;
			}
		}
		if (graph == null || start == null) {
			return Result.empty();
		}
		TrackNode goal = graph.locateNode(level, to);
		if (goal == null) {
			return Result.empty();
		}
		if (start.getLocation()
				.equalsIgnoreDim(goal.getLocation())) {
			return new Result(List.of(start.getLocation()), 0);
		}
		return aStar(graph, start, goal);
	}

	private record OpenEntry(TrackNode node, double g, double f) {}

	private static Result aStar(TrackGraph graph, TrackNode start, TrackNode goal) {
		Vec3 goalPos = goal.getLocation()
				.getLocation();

		Map<TrackNodeLocation, Double> best = new HashMap<>();
		Map<TrackNodeLocation, TrackNode> cameFrom = new HashMap<>();
		Set<TrackNodeLocation> closed = new HashSet<>();
		PriorityQueue<OpenEntry> open = new PriorityQueue<>(Comparator.comparingDouble(OpenEntry::f));

		TrackNodeLocation startLocation = start.getLocation();
		TrackNodeLocation goalLocation = goal.getLocation();
		best.put(startLocation, 0.0);
		open.add(new OpenEntry(start, 0, heuristic(startLocation, goalPos)));

		int expanded = 0;
		while (!open.isEmpty() && expanded++ < MAX_EXPAND) {
			OpenEntry current = open.poll();
			TrackNodeLocation currentLocation = current.node()
					.getLocation();
			if (currentLocation.equalsIgnoreDim(goalLocation)) {
				return reconstruct(cameFrom, startLocation, currentLocation);
			}
			if (!closed.add(currentLocation)) {
				continue;
			}

			Map<TrackNode, TrackEdge> connections;
			try {
				connections = graph.getConnectionsFrom(current.node());
			} catch (Exception e) {
				continue;
			}
			for (Map.Entry<TrackNode, TrackEdge> entry : connections.entrySet()) {
				TrackNode neighbour = entry.getKey();
				TrackEdge edge = entry.getValue();
				if (neighbour == null || edge == null) {
					continue;
				}
				TrackNodeLocation neighbourLocation = neighbour.getLocation();
				if (closed.contains(neighbourLocation)) {
					continue;
				}
				double tentative = current.g() + Math.max(edge.getLength(), 1.0E-3);
				Double known = best.get(neighbourLocation);
				if (known != null && known <= tentative) {
					continue;
				}
				best.put(neighbourLocation, tentative);
				cameFrom.put(neighbourLocation, current.node());
				open.add(new OpenEntry(neighbour, tentative, tentative + heuristic(neighbourLocation, goalPos)));
			}
		}
		return Result.empty();
	}

	private static double heuristic(TrackNodeLocation node, Vec3 goalPos) {
		return node.getLocation()
				.distanceTo(goalPos);
	}

	private static Result reconstruct(Map<TrackNodeLocation, TrackNode> cameFrom, TrackNodeLocation start,
			TrackNodeLocation goal) {
		List<TrackNodeLocation> reversed = new ArrayList<>();
		TrackNodeLocation cursor = goal;
		Set<TrackNodeLocation> guard = new HashSet<>();
		while (cursor != null && guard.add(cursor)) {
			reversed.add(cursor);
			if (cursor.equalsIgnoreDim(start)) {
				break;
			}
			TrackNode previous = cameFrom.get(cursor);
			cursor = previous == null ? null : previous.getLocation();
		}
		if (cursor == null) {
			return Result.empty();
		}
		Collections.reverse(reversed);

		double length = 0;
		for (int i = 1; i < reversed.size(); i++) {
			length += reversed.get(i - 1)
					.getLocation()
					.distanceTo(reversed.get(i)
							.getLocation());
		}
		return new Result(List.copyOf(reversed), length);
	}
}
