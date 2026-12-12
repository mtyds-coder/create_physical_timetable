package com.mtycreate.physicaltimetable.block;

import com.mtycreate.physicaltimetable.blockentity.DispatchTerminalBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 列车调度终端方块。装着物理转向架的载具上放一块，它就会接管这辆车的行驶。
 *
 * <p>交互：
 * <ul>
 *   <li>手持机械动力「列车时刻表」右键 → 把时刻表装进终端</li>
 *   <li>空手右键 → 打开终端界面（编辑内置时刻表、开车、停车）</li>
 *   <li>潜行空手右键 → 把时刻表取回来</li>
 * </ul>
 */
public class DispatchTerminalBlock extends Block implements EntityBlock {

	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

	public DispatchTerminalBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any()
				.setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState()
				.setValue(FACING, context.getHorizontalDirection()
						.getOpposite());
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new DispatchTerminalBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide()) {
			return null;
		}
		return (tickLevel, pos, blockState, blockEntity) -> {
			if (blockEntity instanceof DispatchTerminalBlockEntity terminal) {
				terminal.serverTick();
			}
		};
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (level.isClientSide()) {
			return ItemInteractionResult.SUCCESS;
		}
		if (!(level.getBlockEntity(pos) instanceof DispatchTerminalBlockEntity terminal)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (!terminal.getScheduleItem()
				.isEmpty()) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		if (!(stack.getItem() instanceof com.simibubi.create.content.trains.schedule.ScheduleItem)) {
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		}
		terminal.setScheduleItem(stack.copyWithCount(1));
		if (!player.isCreative()) {
			stack.shrink(1);
		}
		return ItemInteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
			BlockHitResult hit) {
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		if (!(level.getBlockEntity(pos) instanceof DispatchTerminalBlockEntity terminal)) {
			return InteractionResult.PASS;
		}
		if (player.isShiftKeyDown()) {
			ItemStack schedule = terminal.extractScheduleItem();
			if (!schedule.isEmpty() && !player.getInventory()
					.add(schedule)) {
				player.drop(schedule, false);
			}
			return InteractionResult.SUCCESS;
		}
		terminal.openFor(player);
		return InteractionResult.SUCCESS;
	}
}
