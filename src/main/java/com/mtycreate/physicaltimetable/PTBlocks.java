package com.mtycreate.physicaltimetable;

import com.mtycreate.physicaltimetable.block.DispatchTerminalBlock;
import com.simibubi.create.AllCreativeModeTabs;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class PTBlocks {

	public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PhysicalTimetable.MODID);
	public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PhysicalTimetable.MODID);

	public static final DeferredHolder<Block, DispatchTerminalBlock> DISPATCH_TERMINAL = BLOCKS.register(
			"dispatch_terminal",
			() -> new DispatchTerminalBlock(BlockBehaviour.Properties.of()
					.mapColor(MapColor.TERRACOTTA_YELLOW)
					.strength(3.5F)
					.sound(SoundType.METAL)
					.requiresCorrectToolForDrops()));

	public static final DeferredItem<BlockItem> DISPATCH_TERMINAL_ITEM = ITEMS
			.registerSimpleBlockItem("dispatch_terminal", DISPATCH_TERMINAL);

	public static void register(IEventBus modBus) {
		BLOCKS.register(modBus);
		ITEMS.register(modBus);
	}

	/** 挂到机械动力自己的创造模式页签里，和别的 Create 附属一致。 */
	public static void addCreative(BuildCreativeModeTabContentsEvent event) {
		if (event.getTabKey()
				.equals(AllCreativeModeTabs.BASE_CREATIVE_TAB.getKey())) {
			event.accept(DISPATCH_TERMINAL_ITEM.get());
		}
	}
}
