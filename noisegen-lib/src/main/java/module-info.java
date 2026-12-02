/** Procedural noise generation and composition. */
module com.cognitivedynamics.noisegen {
    // Optional: bulk fills use SIMD kernels when this module is present at run time
    // (--add-modules jdk.incubator.vector) and the scalar path otherwise.
    requires static jdk.incubator.vector;

    exports com.cognitivedynamics.noisegen;
    exports com.cognitivedynamics.noisegen.derivatives;
    exports com.cognitivedynamics.noisegen.field;
    exports com.cognitivedynamics.noisegen.generators;
    exports com.cognitivedynamics.noisegen.graph;
    exports com.cognitivedynamics.noisegen.graph.nodes.combiner;
    exports com.cognitivedynamics.noisegen.graph.nodes.fractal;
    exports com.cognitivedynamics.noisegen.graph.nodes.modifier;
    exports com.cognitivedynamics.noisegen.graph.nodes.source;
    exports com.cognitivedynamics.noisegen.graph.nodes.warp;
    exports com.cognitivedynamics.noisegen.graph.util;
    exports com.cognitivedynamics.noisegen.io;
    exports com.cognitivedynamics.noisegen.shaders;
    exports com.cognitivedynamics.noisegen.spatial;
    exports com.cognitivedynamics.noisegen.transforms;
}
