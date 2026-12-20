package com.mtycreate.physicaltimetable.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.crystaelix.simurail.content.bogey.PhysicsBogeyBlockEntity;
import com.mtycreate.physicaltimetable.drive.ScheduleDriven;

/**
 * 给 SimuRail 的物理转向架挂上调度终端可用的控制通道。
 *
 * <p>注意：{@code getSpeed()} 是 Create 的 {@code KineticBlockEntity} 上的方法，
 * 这里没法注入，改由 {@link KineticBlockEntityMixin} 统一拦截。
 */
@Mixin(PhysicsBogeyBlockEntity.class)
public abstract class PhysicsBogeyBlockEntityMixin implements ScheduleDriven {

	@Unique
	private boolean ptDriving = false;
	@Unique
	private float ptRpm = 0;
	@Unique
	private float ptBrake = 0;
	@Unique
	private float ptTraction = 1;
	@Unique
	private float ptSteer = 0;
	@Unique
	private boolean ptSteerActive = false;
	@Unique
	private boolean ptReverse = false;

	@Override
	public boolean physicalTimetable$isDriving() {
		return ptDriving;
	}

	@Override
	public void physicalTimetable$setDrive(boolean driving, float rpm, float brake, float traction) {
		this.ptDriving = driving;
		this.ptRpm = rpm;
		this.ptBrake = Math.max(0, Math.min(1, brake));
		this.ptTraction = Math.max(0, Math.min(1, traction));
	}

	@Override
	public void physicalTimetable$release() {
		this.ptDriving = false;
		this.ptRpm = 0;
		this.ptBrake = 0;
		this.ptTraction = 1;
		this.ptSteer = 0;
		this.ptSteerActive = false;
		this.ptReverse = false;
	}

	@Override
	public void physicalTimetable$setSteer(float steer) {
		this.ptSteer = Math.max(-1, Math.min(1, steer));
		this.ptSteerActive = true;
	}

	@Override
	public void physicalTimetable$clearSteer() {
		this.ptSteer = 0;
		this.ptSteerActive = false;
	}

	@Override
	public void physicalTimetable$setReverse(boolean reverse) {
		this.ptReverse = reverse;
	}

	@Override
	public float physicalTimetable$getSteer() {
		return ptSteer;
	}

	@Override
	public float physicalTimetable$getRpm() {
		return ptRpm;
	}

	@Override
	public float physicalTimetable$getBrake() {
		return ptBrake;
	}

	@Override
	public float physicalTimetable$getTraction() {
		return ptTraction;
	}

	/**
	 * 与 SimuRail 自己那套 红石 / 遥控器 / 导航 的刹车值取最大值，
	 * 这样调度终端不会把玩家按下的紧急制动「抵消」掉。
	 */
	@Inject(method = "getBrakeStrength", at = @At("RETURN"), cancellable = true)
	private void physicalTimetable$brake(CallbackInfoReturnable<Float> cir) {
		if (ptDriving) {
			cir.setReturnValue(Math.max(cir.getReturnValueF(), ptBrake));
		}
	}

	/**
	 * 牵引档位：直接顶掉控制模式算出来的应力倍率，
	 * 让玩家不用再去摆弄转向架的控制模式和红石信号。
	 */
	@Inject(method = "getStressMultiplier", at = @At("RETURN"), cancellable = true)
	private void physicalTimetable$traction(CallbackInfoReturnable<Float> cir) {
		if (ptDriving) {
			cir.setReturnValue(ptTraction);
		} else if (ptReverse) {
			// 线缆模式：动力由红石给，终端只负责把方向翻过来
			cir.setReturnValue(-1f);
		}
	}

	/**
	 * 道岔转向：物理转向架在岔口是按 {@code steerValue} 选边的
	 * （{@code PhysicsBogeyAxle}：0 直行 / <0 左支 / >0 右支），
	 * 所以调度终端要把这个值也接管掉，否则列车只会按红石/遥控摆的方向走。
	 */
	@Inject(method = "getSteerValue", at = @At("HEAD"), cancellable = true)
	private void physicalTimetable$steer(CallbackInfoReturnable<Float> cir) {
		if (ptDriving || ptSteerActive) {
			cir.setReturnValue(ptSteer);
		}
	}
}
