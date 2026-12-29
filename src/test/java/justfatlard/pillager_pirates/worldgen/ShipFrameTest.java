package justfatlard.pillager_pirates.worldgen;

import static org.junit.jupiter.api.Assertions.assertEquals;

import justfatlard.pillager_pirates.ship.ShipType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** A ship is taken away by asking of each block in the world which of hers it was, at every heading. */
class ShipFrameTest {
	@ParameterizedTest
	@EnumSource(Rotation.class)
	void everyBlockIsFoundAgain(Rotation heading) {
		BlockPos origin = new BlockPos(100, 62, -37);
		for (ShipType ship : ShipType.values()) {
			for (BlockPos local : BlockPos.betweenClosed(-6, -4, -3, 6, 9, ship.length + 2)) {
				BlockPos at = PirateShipPiece.toWorld(origin, heading, ship, local.immutable());
				assertEquals(local, PirateShipPiece.toShip(origin, heading, ship, at), ship.id + " " + heading);
			}
		}
	}
}
