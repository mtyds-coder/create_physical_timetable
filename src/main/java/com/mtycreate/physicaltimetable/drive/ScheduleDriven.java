package com.mtycreate.physicaltimetable.drive;

/**
 * 由 {@code PhysicsBogeyBlockEntityMixin} 混入到 SimuRail 的物理转向架上，
 * 让调度终端可以接管这个转向架的「转速 / 刹车 / 牵引」。
 *
 * <p>物理转向架的牵引力是这样算出来的（SimuRail {@code PhysicsBogeyAxle}）：
 * <pre>
 *   targetSpeed = getSpeed() * targetSpeedFactor(0.25) * facingStep * stressSign
 *   driveForce  = min(|targetSpeed - speed|, |targetSpeed|) * stress * driveForceFactor
 * </pre>
 * 所以我们只要改写 {@code getSpeed()}（RPM）就能控制目标速度，
 * 改写 {@code getBrakeStrength()} 与 {@code getStressMultiplier()} 就能控制刹车与牵引强度。
 */
public interface ScheduleDriven {

	boolean physicalTimetable$isDriving();

	void physicalTimetable$setDrive(boolean driving, float rpm, float brake, float traction);

	/** 道岔转向：-1 左支、0 直行、+1 右支。调用后转向接管生效（不需要 setDrive）。 */
	void physicalTimetable$setSteer(float steer);

	/** 取消转向接管（释放时也会自动取消）。 */
	void physicalTimetable$clearSteer();

	/**
	 * 线缆模式下的「倒车」：不改网络转速，而是把应力倍率取负，
	 * 让 {@code targetSpeed} 的符号反过来。
	 */
	void physicalTimetable$setReverse(boolean reverse);

	void physicalTimetable$release();

	float physicalTimetable$getRpm();

	float physicalTimetable$getBrake();

	float physicalTimetable$getTraction();

	float physicalTimetable$getSteer();
}
