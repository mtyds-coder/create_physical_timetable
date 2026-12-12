package com.mtycreate.physicaltimetable.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.mtycreate.physicaltimetable.drive.ScheduleDriven;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;

/**
 * 接管被调度的物理转向架的「表观转速」。
 *
 * <p>物理转向架是 {@code KineticBlockEntity}，它的 {@code getSpeed()} 平时返回动力网络的 RPM。
 * SimuRail 用它换算成轨道方向上的目标速度，所以我们在这里把返回值换成调度终端下发的 RPM，
 * 就能在不碰物理引擎、不碰动力网络的前提下把车「开」起来。
 *
 * <p>只在 {@link ScheduleDriven} 并且终端确实在驱动时才接管，其它场景（包括普通列车、
 * 手动遥控、红石控制）完全不受影响。
 */
@Mixin(KineticBlockEntity.class)
public class KineticBlockEntityMixin {

	@Inject(method = "getSpeed", at = @At("HEAD"), cancellable = true)
	private void physicalTimetable$getSpeed(CallbackInfoReturnable<Float> cir) {
		if (this instanceof ScheduleDriven driven && driven.physicalTimetable$isDriving()) {
			cir.setReturnValue(driven.physicalTimetable$getRpm());
		}
	}
}
