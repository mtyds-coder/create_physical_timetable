package com.mtycreate.physicaltimetable;

import com.mtycreate.physicaltimetable.blockentity.DispatchTerminalBlockEntity;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class PTBlockEntities {

	public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
			DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, PhysicalTimetable.MODID);

	public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DispatchTerminalBlockEntity>> DISPATCH_TERMINAL =
			BLOCK_ENTITIES.register("dispatch_terminal",
					() -> BlockEntityType.Builder.of(DispatchTerminalBlockEntity::new,
							PTBlocks.DISPATCH_TERMINAL.get())
							.build(null));

	public static void register(IEventBus modBus) {
		BLOCK_ENTITIES.register(modBus);
	}

	private PTBlockEntities() {}
}
