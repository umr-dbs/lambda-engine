package de.umr.lambda.rest.engine.attentionindex.predicateindex.rtree;

import de.umr.chronicledb.common.util.KeyValue;
import de.umr.chronicledb.index.rtree.chooseSubtree.RStarRevisedChooseSubtree;
import de.umr.chronicledb.index.rtree.chooseSubtree.RTreeChooseSubtree;
import de.umr.chronicledb.index.rtree.ndgeometry.NDCoordinate;
import de.umr.chronicledb.index.rtree.ndgeometry.NDRectangle;
import de.umr.chronicledb.index.rtree.overflowTreatment.RTreeOverflowTreatment;
import de.umr.chronicledb.index.rtree.split.RStarRevisedSplit;
import de.umr.chronicledb.index.rtree.split.RTreeSplit;
import lombok.Getter;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;

import java.util.function.Function;

@Getter
public class RtreeConfig {

    //RTree constants
    private final int entriesPerPage = 20;
    private final RTreeSplit<KeyValue<Geometry,Integer>> split = new RStarRevisedSplit<>();
    private final RTreeChooseSubtree<KeyValue<Geometry,Integer>> chooseSubtree = new RStarRevisedChooseSubtree<>();
    private final RTreeOverflowTreatment.OverflowTreatments overflowTreatments = RTreeOverflowTreatment.OverflowTreatments.RStar;
    private final Function<KeyValue<Geometry,Integer>, NDRectangle> keyFunc = kv -> {
        Envelope env = kv.getKey().getEnvelopeInternal();
        NDCoordinate min = new NDCoordinate(env.getMinX(), env.getMinY());
        NDCoordinate max = new NDCoordinate(env.getMaxX(), env.getMaxY());
        return new NDRectangle(min, max);
    };
}
