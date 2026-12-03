package justfatlard.pillager_pirates.integration;

import justfatlard.pillager_pirates.PillagerPirates;
import justfatlard.pillager_pirates.ship.Blueprint;
import justfatlard.pillager_pirates.ship.ShipType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Map;

/**
 * A model of the ship in a bottle, made by Minicraft when it is installed: the captain's keepsake on
 * the chart table, a miniature of the very ship it stands in.
 *
 * <p>Reached by reflection, through Minicraft's {@code DreamMiniatures.standAt}, which takes only
 * vanilla types: no build dependency either way, and nothing happens without Minicraft.
 */
public final class MinicraftModels {
	private MinicraftModels() {}

	private static final String MINICRAFT = "minicraft-justfatlard";
	private static Method standAt;
	private static boolean missing;

	public static void shipInABottle(LevelAccessor level, BlockPos at, Blueprint blueprint, ShipType ship) {
		Method stand = standAt();
		if (stand == null) return;
		BoundingBox bounds = blueprint.bounds();
		BlockState[][][] model = new BlockState[bounds.getXSpan()][bounds.getYSpan()][bounds.getZSpan()];
		for (Map.Entry<BlockPos, BlockState> entry : blueprint.blocks().entrySet()) {
			BlockPos pos = entry.getKey();
			model[pos.getX() - bounds.minX()][pos.getY() - bounds.minY()][pos.getZ() - bounds.minZ()] = entry.getValue();
		}
		String name = ship.id.substring(0, 1).toUpperCase(Locale.ROOT) + ship.id.substring(1) + " in a Bottle";
		try {
			stand.invoke(null, level, at, model, name, "bottle");
		} catch (ReflectiveOperationException e) {
			PillagerPirates.LOGGER.warn("Minicraft could not make a ship in a bottle", e);
		}
	}

	private static synchronized Method standAt() {
		if (standAt != null || missing) return standAt;
		if (!FabricLoader.getInstance().isModLoaded(MINICRAFT)) {
			missing = true;
			return null;
		}
		try {
			standAt = Class.forName("justfatlard.minicraft.dream.DreamMiniatures").getMethod("standAt",
				LevelAccessor.class, BlockPos.class, BlockState[][][].class, String.class, String.class);
		} catch (ReflectiveOperationException e) {
			PillagerPirates.LOGGER.warn("Minicraft is installed but has no way to stand a model; no ship in a bottle", e);
			missing = true;
		}
		return standAt;
	}
}
