// FastNoiseLite Nouveau for Slang: a port of the com.cognitivedynamics.noisegen FastNoiseLite facade.
//
// MIT License
//
// Copyright(c) 2023 Jordan Peck (jordan.me2@gmail.com)
// Copyright(c) 2023 Contributors
//
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files(the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and / or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions :
//
// The above copyright notice and this permission notice shall be included in all
// copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
// SOFTWARE.
//
// What it covers: OpenSimplex2, OpenSimplex2S, Perlin, Value, ValueCubic and Cellular noise in 2D and 3D; the
// facade's frequency scaling, 2D OpenSimplex skew and 3D rotation types; the FBm, Ridged, PingPong, Billow and
// HybridMulti fractals; and domain warp (single, progressive, independent) for every DomainWarpType in 2D and 3D.
// Each function follows the Java source it names, operation for operation.
//
// Use: #include "fastnoiselite.slang" (or import fastnoiselite;), fill an FnlSettings (fnlDefaultSettings() gives the
// facade's defaults), then call fnlGetNoise2D / fnlGetNoise3D / fnlDomainWarp2D / fnlDomainWarp3D.
//
// Precision contract. The Java facade keeps coordinates in double until each lattice offset is cast to float; this
// port works in 32-bit float throughout (no FP64 or INT64, so it builds for Metal as well as SPIR-V).
// - Given the same lattice-space float coordinates, every generator and fractal (lacunarity 2) reproduces Java bit
//   for bit when built without contraction, as DynamisGPU's ShaderBuild builds (-O0, NoContraction, Metal
//   contract(off)), and where sqrt and division round correctly (Euclidean cellular, Distance2Div).
// - The world-to-lattice steps (frequency multiply, 2D skew, 3D rotation, octave scaling) round to float, so world-
//   space results differ by that rounding times the field's slope. Measured maxima against the Java facade:
//   |coordinate| <= 1e3: 1.8e-5 at default settings (within 1e-5 for all but the OpenSimplex2 PingPong and Ridged
//   3D fractals), 5.2e-5 at f = 0.023 with 5 octaves; <= 1e4: 4.2e-4; <= 1e5: 2.6e-3. The error grows linearly with
//   |coordinate * frequency|.
// - Lattice cells are 32-bit ints: |coordinate * frequency * lacunarity^(octaves - 1)| must stay below 2^31, and
//   well below 2^24 for a useful fractional part.
//
// Integer hashing relies on 32-bit two's-complement wraparound, as GPU int arithmetic does. A C++ build of this
// module (slangc -target cpp) must be compiled with -fwrapv and C++20 for the same semantics.

// ---- Enumerations: each value is the ordinal of the matching Java enum in FastNoiseLite. ----

// FastNoiseLite.NoiseType
static const int FNL_NOISE_OPENSIMPLEX2 = 0;
static const int FNL_NOISE_OPENSIMPLEX2S = 1;
static const int FNL_NOISE_CELLULAR = 2;
static const int FNL_NOISE_PERLIN = 3;
static const int FNL_NOISE_VALUE_CUBIC = 4;
static const int FNL_NOISE_VALUE = 5;

// FastNoiseLite.RotationType3D
static const int FNL_ROTATION_NONE = 0;
static const int FNL_ROTATION_IMPROVE_XY_PLANES = 1;
static const int FNL_ROTATION_IMPROVE_XZ_PLANES = 2;

// FastNoiseLite.FractalType
static const int FNL_FRACTAL_NONE = 0;
static const int FNL_FRACTAL_FBM = 1;
static const int FNL_FRACTAL_RIDGED = 2;
static const int FNL_FRACTAL_PINGPONG = 3;
static const int FNL_FRACTAL_DOMAIN_WARP_PROGRESSIVE = 4;
static const int FNL_FRACTAL_DOMAIN_WARP_INDEPENDENT = 5;
static const int FNL_FRACTAL_BILLOW = 6;
static const int FNL_FRACTAL_HYBRID_MULTI = 7;

// FastNoiseLite.CellularDistanceFunction
static const int FNL_CELLULAR_DISTANCE_EUCLIDEAN = 0;
static const int FNL_CELLULAR_DISTANCE_EUCLIDEAN_SQ = 1;
static const int FNL_CELLULAR_DISTANCE_MANHATTAN = 2;
static const int FNL_CELLULAR_DISTANCE_HYBRID = 3;

// FastNoiseLite.CellularReturnType
static const int FNL_CELLULAR_RETURN_CELL_VALUE = 0;
static const int FNL_CELLULAR_RETURN_DISTANCE = 1;
static const int FNL_CELLULAR_RETURN_DISTANCE2 = 2;
static const int FNL_CELLULAR_RETURN_DISTANCE2_ADD = 3;
static const int FNL_CELLULAR_RETURN_DISTANCE2_SUB = 4;
static const int FNL_CELLULAR_RETURN_DISTANCE2_MUL = 5;
static const int FNL_CELLULAR_RETURN_DISTANCE2_DIV = 6;

// FastNoiseLite.DomainWarpType
static const int FNL_DOMAIN_WARP_OPENSIMPLEX2 = 0;
static const int FNL_DOMAIN_WARP_OPENSIMPLEX2_REDUCED = 1;
static const int FNL_DOMAIN_WARP_BASIC_GRID = 2;

// NoiseTypes.TransformType3D (internal: derived from the rotation type and the noise or warp type)
static const int FNL_TRANSFORM_NONE = 0;
static const int FNL_TRANSFORM_IMPROVE_XY_PLANES = 1;
static const int FNL_TRANSFORM_IMPROVE_XZ_PLANES = 2;
static const int FNL_TRANSFORM_DEFAULT_OPENSIMPLEX2 = 3;

// ---- Settings ----

// The facade's settings, one 32-bit field each, in this order (64 bytes; std140, std430 and scalar layouts agree).
// NoiseShaders.settingsWords(FastNoiseLite) in Java returns the same 16 words. The enum fields hold the ordinals
// above. reserved pads the struct to 16 words and is ignored.
struct FnlSettings
{
    int seed;                     // SetSeed, default 1337
    float frequency;              // SetFrequency, default 0.01
    int noiseType;                // SetNoiseType, default FNL_NOISE_OPENSIMPLEX2
    int rotationType3D;           // SetRotationType3D, default FNL_ROTATION_NONE
    int fractalType;              // SetFractalType, default FNL_FRACTAL_NONE
    int octaves;                  // SetFractalOctaves, default 3 (must be >= 1)
    float lacunarity;             // SetFractalLacunarity, default 2
    float gain;                   // SetFractalGain, default 0.5
    float weightedStrength;       // SetFractalWeightedStrength, default 0
    float pingPongStrength;       // SetFractalPingPongStrength, default 2
    int cellularDistanceFunction; // SetCellularDistanceFunction, default FNL_CELLULAR_DISTANCE_EUCLIDEAN_SQ
    int cellularReturnType;       // SetCellularReturnType, default FNL_CELLULAR_RETURN_DISTANCE
    float cellularJitter;         // SetCellularJitter, default 1
    int domainWarpType;           // SetDomainWarpType, default FNL_DOMAIN_WARP_OPENSIMPLEX2
    float domainWarpAmp;          // SetDomainWarpAmp, default 1
    int reserved;                 // padding, ignored
};

// The settings of a new FastNoiseLite(): the facade's defaults.
FnlSettings fnlDefaultSettings()
{
    FnlSettings s;
    s.seed = 1337;
    s.frequency = 0.01f;
    s.noiseType = FNL_NOISE_OPENSIMPLEX2;
    s.rotationType3D = FNL_ROTATION_NONE;
    s.fractalType = FNL_FRACTAL_NONE;
    s.octaves = 3;
    s.lacunarity = 2.0f;
    s.gain = 0.5f;
    s.weightedStrength = 0.0f;
    s.pingPongStrength = 2.0f;
    s.cellularDistanceFunction = FNL_CELLULAR_DISTANCE_EUCLIDEAN_SQ;
    s.cellularReturnType = FNL_CELLULAR_RETURN_DISTANCE;
    s.cellularJitter = 1.0f;
    s.domainWarpType = FNL_DOMAIN_WARP_OPENSIMPLEX2;
    s.domainWarpAmp = 1.0f;
    s.reserved = 0;
    return s;
}

// ---- Constants (NoiseUtils and the generators). Float values are the ones Java folds at compile time. ----

static const int FNL_PRIME_X = 501125321;
static const int FNL_PRIME_Y = 1136930381;
static const int FNL_PRIME_Z = 1720413743;
static const int FNL_HASH_MULTIPLIER = 0x27d4eb2d;

// Float.MAX_VALUE, from its bits
#define FNL_FLOAT_MAX asfloat(0x7F7FFFFFu)
// 1 / 2147483648.0f = 2^-31, from its bits
#define FNL_INV_2_31 asfloat(0x30000000u)

// OpenSimplex2 2D: G2 = (3 - SQRT3) / 6 with SQRT3 = 1.7320508f, and the float expressions built from it.
#define FNL_G2 asfloat(0x3e58658cu)                 // 0.21132487f
#define FNL_G2_MINUS_1 asfloat(0xbf49e69du)         // G2 - 1 = -0.7886751f
#define FNL_2G2_MINUS_1 asfloat(0xbf13cd3au)        // 2 * G2 - 1 = -0.57735026f
#define FNL_1_MINUS_2G2 asfloat(0x3f13cd3au)        // 1 - 2 * G2 = 0.57735026f
#define FNL_3G2_MINUS_2 asfloat(0xbfaed9ecu)        // 3 * G2 - 2 = -1.3660254f
#define FNL_3G2_MINUS_1 asfloat(0xbebb67aeu)        // 3 * G2 - 1 = -0.3660254f
#define FNL_1_MINUS_G2 asfloat(0x3f49e69du)         // 1 - G2 = 0.7886751f
#define FNL_SIMPLEX_C_T asfloat(0x4049e69du)        // 2 * (1 - 2 * G2) * (1 / G2 - 2) = 3.1547005f
#define FNL_SIMPLEX_C_K asfloat(0xbf2aaaaau)        // -2 * (1 - 2 * G2) * (1 - 2 * G2) = -0.6666666f
#define FNL_TWO_THIRDS asfloat(0x3f2aaaabu)         // 2.0f / 3.0f, and (float) (2.0 / 3.0)

// The facade's 2D skew (sqrt(3) - 1) / 2 in double, rounded to float; domain warp computes it in float instead.
#define FNL_F2_NOISE asfloat(0x3ebb67afu)           // 0.36602542f
#define FNL_F2_WARP asfloat(0x3ebb67aeu)            // 0.5f * (SQRT3 - 1) = 0.3660254f

// ImproveXYPlanes / ImproveXZPlanes rotation constants
#define FNL_ROT_S2 asfloat(0xbe58658cu)             // -0.211324865405187
#define FNL_ROT_R3 asfloat(0x3f13cd3au)             // 0.577350269189626

// Output scales
#define FNL_SCALE_OPENSIMPLEX2_2D asfloat(0x42c7ac78u)   // 99.83685446303647f
#define FNL_SCALE_OPENSIMPLEX2_3D asfloat(0x4202c6f2u)   // 32.69428253173828125f
#define FNL_SCALE_OPENSIMPLEX2S_2D asfloat(0x4191ef8au)  // 18.24196194486065f
#define FNL_SCALE_OPENSIMPLEX2S_3D asfloat(0x4110bc86u)  // 9.046026385208288f
#define FNL_SCALE_PERLIN_2D asfloat(0x3fb65ed6u)         // 1.4247691104677813f
#define FNL_SCALE_PERLIN_3D asfloat(0x3f770517u)         // 0.964921414852142333984375f
#define FNL_SCALE_VALUE_CUBIC_2D asfloat(0x3ee38e39u)    // 1 / (1.5f * 1.5f)
#define FNL_SCALE_VALUE_CUBIC_3D asfloat(0x3e97b426u)    // 1 / (1.5f * 1.5f * 1.5f)
#define FNL_WARP_AMP_OPENSIMPLEX2_2D asfloat(0x4219227fu) // 38.283687591552734375f
#define FNL_WARP_AMP_OPENSIMPLEX2_3D asfloat(0x4202c6f2u) // 32.69428253173828125f
#define FNL_WARP_AMP_REDUCED_3D asfloat(0x40f6e9e0u)     // 7.71604938271605f
#define FNL_CELLULAR_JITTER_2D asfloat(0x3edfc08eu)      // 0.43701595f
#define FNL_CELLULAR_JITTER_3D asfloat(0x3ecad353u)      // 0.39614353f

// ---- Lookup tables (NoiseGradients), generated from the Java tables ----

static const float FNL_GRADIENTS_2D[256] =
{
    0.13052619f, 0.9914449f, 0.38268343f, 0.9238795f, 0.6087614f, 0.7933533f, 0.7933533f, 0.6087614f,
    0.9238795f, 0.38268343f, 0.9914449f, 0.13052619f, 0.9914449f, -0.13052619f, 0.9238795f, -0.38268343f,
    0.7933533f, -0.6087614f, 0.6087614f, -0.7933533f, 0.38268343f, -0.9238795f, 0.13052619f, -0.9914449f,
    -0.13052619f, -0.9914449f, -0.38268343f, -0.9238795f, -0.6087614f, -0.7933533f, -0.7933533f, -0.6087614f,
    -0.9238795f, -0.38268343f, -0.9914449f, -0.13052619f, -0.9914449f, 0.13052619f, -0.9238795f, 0.38268343f,
    -0.7933533f, 0.6087614f, -0.6087614f, 0.7933533f, -0.38268343f, 0.9238795f, -0.13052619f, 0.9914449f,
    0.13052619f, 0.9914449f, 0.38268343f, 0.9238795f, 0.6087614f, 0.7933533f, 0.7933533f, 0.6087614f,
    0.9238795f, 0.38268343f, 0.9914449f, 0.13052619f, 0.9914449f, -0.13052619f, 0.9238795f, -0.38268343f,
    0.7933533f, -0.6087614f, 0.6087614f, -0.7933533f, 0.38268343f, -0.9238795f, 0.13052619f, -0.9914449f,
    -0.13052619f, -0.9914449f, -0.38268343f, -0.9238795f, -0.6087614f, -0.7933533f, -0.7933533f, -0.6087614f,
    -0.9238795f, -0.38268343f, -0.9914449f, -0.13052619f, -0.9914449f, 0.13052619f, -0.9238795f, 0.38268343f,
    -0.7933533f, 0.6087614f, -0.6087614f, 0.7933533f, -0.38268343f, 0.9238795f, -0.13052619f, 0.9914449f,
    0.13052619f, 0.9914449f, 0.38268343f, 0.9238795f, 0.6087614f, 0.7933533f, 0.7933533f, 0.6087614f,
    0.9238795f, 0.38268343f, 0.9914449f, 0.13052619f, 0.9914449f, -0.13052619f, 0.9238795f, -0.38268343f,
    0.7933533f, -0.6087614f, 0.6087614f, -0.7933533f, 0.38268343f, -0.9238795f, 0.13052619f, -0.9914449f,
    -0.13052619f, -0.9914449f, -0.38268343f, -0.9238795f, -0.6087614f, -0.7933533f, -0.7933533f, -0.6087614f,
    -0.9238795f, -0.38268343f, -0.9914449f, -0.13052619f, -0.9914449f, 0.13052619f, -0.9238795f, 0.38268343f,
    -0.7933533f, 0.6087614f, -0.6087614f, 0.7933533f, -0.38268343f, 0.9238795f, -0.13052619f, 0.9914449f,
    0.13052619f, 0.9914449f, 0.38268343f, 0.9238795f, 0.6087614f, 0.7933533f, 0.7933533f, 0.6087614f,
    0.9238795f, 0.38268343f, 0.9914449f, 0.13052619f, 0.9914449f, -0.13052619f, 0.9238795f, -0.38268343f,
    0.7933533f, -0.6087614f, 0.6087614f, -0.7933533f, 0.38268343f, -0.9238795f, 0.13052619f, -0.9914449f,
    -0.13052619f, -0.9914449f, -0.38268343f, -0.9238795f, -0.6087614f, -0.7933533f, -0.7933533f, -0.6087614f,
    -0.9238795f, -0.38268343f, -0.9914449f, -0.13052619f, -0.9914449f, 0.13052619f, -0.9238795f, 0.38268343f,
    -0.7933533f, 0.6087614f, -0.6087614f, 0.7933533f, -0.38268343f, 0.9238795f, -0.13052619f, 0.9914449f,
    0.13052619f, 0.9914449f, 0.38268343f, 0.9238795f, 0.6087614f, 0.7933533f, 0.7933533f, 0.6087614f,
    0.9238795f, 0.38268343f, 0.9914449f, 0.13052619f, 0.9914449f, -0.13052619f, 0.9238795f, -0.38268343f,
    0.7933533f, -0.6087614f, 0.6087614f, -0.7933533f, 0.38268343f, -0.9238795f, 0.13052619f, -0.9914449f,
    -0.13052619f, -0.9914449f, -0.38268343f, -0.9238795f, -0.6087614f, -0.7933533f, -0.7933533f, -0.6087614f,
    -0.9238795f, -0.38268343f, -0.9914449f, -0.13052619f, -0.9914449f, 0.13052619f, -0.9238795f, 0.38268343f,
    -0.7933533f, 0.6087614f, -0.6087614f, 0.7933533f, -0.38268343f, 0.9238795f, -0.13052619f, 0.9914449f,
    0.38268343f, 0.9238795f, 0.9238795f, 0.38268343f, 0.9238795f, -0.38268343f, 0.38268343f, -0.9238795f,
    -0.38268343f, -0.9238795f, -0.9238795f, -0.38268343f, -0.9238795f, 0.38268343f, -0.38268343f, 0.9238795f,
};

static const float FNL_RAND_VECS_2D[512] =
{
    -0.2700222f, -0.9628541f, 0.38630927f, -0.9223693f, 0.04444859f, -0.9990117f, -0.59925234f, -0.80056024f,
    -0.781928f, 0.62336874f, 0.9464672f, 0.32279992f, -0.6514147f, -0.7587219f, 0.93784726f, 0.34704837f,
    -0.8497876f, -0.52712524f, -0.87904257f, 0.47674325f, -0.8923003f, -0.45144236f, -0.37984443f, -0.9250504f,
    -0.9951651f, 0.09821638f, 0.7724398f, -0.635088f, 0.75732833f, -0.6530343f, -0.9928005f, -0.119780056f,
    -0.05326657f, 0.99858034f, 0.97542536f, -0.22033007f, -0.76650184f, 0.64224213f, 0.9916367f, 0.12906061f,
    -0.99469686f, 0.10285038f, -0.53792053f, -0.8429955f, 0.50228155f, -0.86470413f, 0.45598215f, -0.8899889f,
    -0.8659131f, -0.50019443f, 0.08794584f, -0.9961253f, -0.5051685f, 0.8630207f, 0.7753185f, -0.6315704f,
    -0.69219446f, 0.72171104f, -0.51916593f, -0.85467345f, 0.8978623f, -0.4402764f, -0.17067741f, 0.98532695f,
    -0.935343f, -0.35374206f, -0.99924046f, 0.038967468f, -0.2882064f, -0.9575683f, -0.96638113f, 0.2571138f,
    -0.87597144f, -0.48236302f, -0.8303123f, -0.55729836f, 0.051101338f, -0.99869347f, -0.85583735f, -0.51724505f,
    0.098870255f, 0.9951003f, 0.9189016f, 0.39448678f, -0.24393758f, -0.96979094f, -0.81214094f, -0.5834613f,
    -0.99104315f, 0.13354214f, 0.8492424f, -0.52800316f, -0.9717839f, -0.23587295f, 0.9949457f, 0.10041421f,
    0.6241065f, -0.7813392f, 0.6629103f, 0.74869883f, -0.7197418f, 0.6942418f, -0.8143371f, -0.58039224f,
    0.10452105f, -0.9945227f, -0.10659261f, -0.99430275f, 0.44579968f, -0.8951328f, 0.105547406f, 0.99441427f,
    -0.9927903f, 0.11986445f, -0.83343667f, 0.55261505f, 0.9115562f, -0.4111756f, 0.8285545f, -0.55990845f,
    0.7217098f, -0.6921958f, 0.49404928f, -0.8694339f, -0.36523214f, -0.9309165f, -0.9696607f, 0.24445485f,
    0.089255095f, -0.9960088f, 0.5354071f, -0.8445941f, -0.10535762f, 0.9944344f, -0.98902845f, 0.1477251f,
    0.004856105f, 0.9999882f, 0.98855984f, 0.15082914f, 0.92861295f, -0.37104982f, -0.5832394f, -0.8123003f,
    0.30152076f, 0.9534596f, -0.95751107f, 0.28839657f, 0.9715802f, -0.23671055f, 0.2299818f, 0.97319496f,
    0.9557638f, -0.2941352f, 0.7409561f, 0.67155343f, -0.9971514f, -0.07542631f, 0.69057107f, -0.7232645f,
    -0.2907137f, -0.9568101f, 0.5912778f, -0.80646795f, -0.94545925f, -0.3257405f, 0.66644555f, 0.7455537f,
    0.6236135f, 0.78173286f, 0.9126994f, -0.40863165f, -0.8191762f, 0.57354194f, -0.8812746f, -0.4726046f,
    0.99533135f, 0.09651673f, 0.98556507f, -0.16929697f, -0.8495981f, 0.52743065f, 0.6174854f, -0.78658235f,
    0.85081565f, 0.5254643f, 0.99850327f, -0.0546925f, 0.19713716f, -0.98037595f, 0.66078556f, -0.7505747f,
    -0.030974941f, 0.9995202f, -0.6731661f, 0.73949134f, -0.71950185f, -0.69449055f, 0.97275114f, 0.2318516f,
    0.9997059f, -0.02425069f, 0.44217876f, -0.89692694f, 0.9981351f, -0.061043672f, -0.9173661f, -0.39804456f,
    -0.81500566f, -0.579453f, -0.87893313f, 0.476945f, 0.015860584f, 0.99987423f, -0.8095465f, 0.5870558f,
    -0.9165899f, -0.39982867f, -0.8023543f, 0.5968481f, -0.5176738f, 0.85557806f, -0.8154407f, -0.57884055f,
    0.40220103f, -0.91555136f, -0.9052557f, -0.4248672f, 0.7317446f, 0.681579f, -0.56476325f, -0.825253f,
    -0.8403276f, -0.54207885f, -0.93142813f, 0.36392525f, 0.52381986f, 0.85182905f, 0.7432804f, -0.66898f,
    -0.9853716f, -0.17041974f, 0.46014687f, 0.88784283f, 0.8258554f, 0.56388193f, 0.6182366f, 0.785992f,
    0.83315027f, -0.55304664f, 0.15003075f, 0.9886813f, -0.6623304f, -0.7492119f, -0.66859865f, 0.74362344f,
    0.7025606f, 0.7116239f, -0.54193896f, -0.84041786f, -0.33886164f, 0.9408362f, 0.833153f, 0.55304253f,
    -0.29897207f, -0.95426184f, 0.2638523f, 0.9645631f, 0.12410874f, -0.9922686f, -0.7282649f, -0.6852957f,
    0.69625f, 0.71779937f, -0.91835356f, 0.395761f, -0.6326102f, -0.7744703f, -0.9331892f, -0.35938552f,
    -0.11537793f, -0.99332166f, 0.9514975f, -0.30765656f, -0.08987977f, -0.9959526f, 0.6678497f, 0.7442962f,
    0.79524004f, -0.6062947f, -0.6462007f, -0.7631675f, -0.27335986f, 0.96191186f, 0.966959f, -0.25493184f,
    -0.9792895f, 0.20246519f, -0.5369503f, -0.84361386f, -0.27003646f, -0.9628501f, -0.6400277f, 0.76835185f,
    -0.78545374f, -0.6189204f, 0.060059056f, -0.9981948f, -0.024557704f, 0.9996984f, -0.65983623f, 0.7514095f,
    -0.62538946f, -0.7803128f, -0.6210409f, -0.7837782f, 0.8348889f, 0.55041856f, -0.15922752f, 0.9872419f,
    0.83676225f, 0.54756635f, -0.8675754f, -0.4973057f, -0.20226626f, -0.97933054f, 0.939919f, 0.34139755f,
    0.98774046f, -0.1561049f, -0.90344554f, 0.42870283f, 0.12698042f, -0.9919052f, -0.3819601f, 0.92417884f,
    0.9754626f, 0.22016525f, -0.32040158f, -0.94728184f, -0.9874761f, 0.15776874f, 0.025353484f, -0.99967855f,
    0.4835131f, -0.8753371f, -0.28508f, -0.9585037f, -0.06805516f, -0.99768156f, -0.7885244f, -0.61500347f,
    0.3185392f, -0.9479097f, 0.8880043f, 0.45983514f, 0.64769214f, -0.76190215f, 0.98202413f, 0.18875542f,
    0.93572754f, -0.35272372f, -0.88948953f, 0.45695552f, 0.7922791f, 0.6101588f, 0.74838185f, 0.66326815f,
    -0.728893f, -0.68462765f, 0.8729033f, -0.48789328f, 0.8288346f, 0.5594937f, 0.08074567f, 0.99673474f,
    0.97991484f, -0.1994165f, -0.5807307f, -0.81409574f, -0.47000498f, -0.8826638f, 0.2409493f, 0.9705377f,
    0.9437817f, -0.33056942f, -0.89279985f, -0.45045355f, -0.80696225f, 0.59060305f, 0.062589735f, 0.99803936f,
    -0.93125975f, 0.36435598f, 0.57774496f, 0.81621736f, -0.3360096f, -0.9418586f, 0.69793206f, -0.71616393f,
    -0.0020081573f, -0.999998f, -0.18272944f, -0.98316324f, -0.6523912f, 0.7578824f, -0.43026268f, -0.9027037f,
    -0.9985126f, -0.054520912f, -0.010281022f, -0.99994713f, -0.49460712f, 0.86911666f, -0.299935f, 0.95395964f,
    0.8165472f, 0.5772787f, 0.26974604f, 0.9629315f, -0.7306287f, -0.68277496f, -0.7590952f, -0.65097964f,
    -0.9070538f, 0.4210146f, -0.5104861f, -0.859886f, 0.86133504f, 0.5080373f, 0.50078815f, -0.8655699f,
    -0.6541582f, 0.7563578f, -0.83827555f, -0.54524684f, 0.6940071f, 0.7199682f, 0.06950936f, 0.9975813f,
    0.17029423f, -0.9853933f, 0.26959732f, 0.9629731f, 0.55196124f, -0.83386976f, 0.2256575f, -0.9742067f,
    0.42152628f, -0.9068162f, 0.48818734f, -0.87273884f, -0.3683855f, -0.92967314f, -0.98253906f, 0.18605645f,
    0.81256473f, 0.582871f, 0.3196461f, -0.947537f, 0.9570914f, 0.28978625f, -0.6876655f, -0.7260276f,
    -0.9988771f, -0.04737673f, -0.1250179f, 0.9921545f, -0.82801336f, 0.56070834f, 0.93248636f, -0.36120513f,
    0.63946533f, 0.7688199f, -0.016238471f, -0.99986815f, -0.99550146f, -0.094746135f, -0.8145332f, 0.580117f,
    0.4037328f, -0.91487694f, 0.9944263f, 0.10543368f, -0.16247116f, 0.9867133f, -0.9949488f, -0.10038388f,
    -0.69953024f, 0.714603f, 0.5263415f, -0.85027325f, -0.5395222f, 0.8419714f, 0.65793705f, 0.7530729f,
    0.014267588f, -0.9998982f, -0.6734384f, 0.7392433f, 0.6394121f, -0.7688642f, 0.9211571f, 0.38919085f,
    -0.14663722f, -0.98919034f, -0.7823181f, 0.6228791f, -0.5039611f, -0.8637264f, -0.774312f, -0.632804f,
};

static const float FNL_GRADIENTS_3D[256] =
{
    0.0f, 1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f,
    1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f,
    1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f, 0.0f,
    0.0f, 1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f,
    1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f,
    1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f, 0.0f,
    0.0f, 1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f,
    1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f,
    1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f, 0.0f,
    0.0f, 1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f,
    1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f,
    1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f, 0.0f,
    0.0f, 1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f,
    1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f, -1.0f, 0.0f,
    1.0f, 1.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 1.0f, -1.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f, 0.0f,
    1.0f, 1.0f, 0.0f, 0.0f, 0.0f, -1.0f, 1.0f, 0.0f, -1.0f, 1.0f, 0.0f, 0.0f, 0.0f, -1.0f, -1.0f, 0.0f,
};

static const float FNL_RAND_VECS_3D[1024] =
{
    -0.7292737f, -0.66184396f, 0.17355819f, 0.0f, 0.7902921f, -0.5480887f, -0.2739291f, 0.0f,
    0.7217579f, 0.62262124f, -0.3023381f, 0.0f, 0.5656831f, -0.8208298f, -0.079000026f, 0.0f,
    0.76004905f, -0.55559796f, -0.33709997f, 0.0f, 0.37139457f, 0.50112647f, 0.78162545f, 0.0f,
    -0.12770624f, -0.4254439f, -0.8959289f, 0.0f, -0.2881561f, -0.5815839f, 0.7607406f, 0.0f,
    0.5849561f, -0.6628202f, -0.4674352f, 0.0f, 0.33071712f, 0.039165374f, 0.94291687f, 0.0f,
    0.8712122f, -0.41133744f, -0.26793817f, 0.0f, 0.580981f, 0.7021916f, 0.41156778f, 0.0f,
    0.5037569f, 0.6330057f, -0.5878204f, 0.0f, 0.44937122f, 0.6013902f, 0.6606023f, 0.0f,
    -0.6878404f, 0.090188906f, -0.7202372f, 0.0f, -0.59589565f, -0.64693505f, 0.47579765f, 0.0f,
    -0.5127052f, 0.1946922f, -0.83619875f, 0.0f, -0.99115074f, -0.054102764f, -0.12121531f, 0.0f,
    -0.21497211f, 0.9720882f, -0.09397608f, 0.0f, -0.7518651f, -0.54280573f, 0.37424695f, 0.0f,
    0.5237069f, 0.8516377f, -0.021078179f, 0.0f, 0.6333505f, 0.19261672f, -0.74951047f, 0.0f,
    -0.06788242f, 0.39983058f, 0.9140719f, 0.0f, -0.55386287f, -0.47298968f, -0.6852129f, 0.0f,
    -0.72614557f, -0.5911991f, 0.35099334f, 0.0f, -0.9229275f, -0.17828088f, 0.34120494f, 0.0f,
    -0.6968815f, 0.65112746f, 0.30064803f, 0.0f, 0.96080446f, -0.20983632f, -0.18117249f, 0.0f,
    0.068171464f, -0.9743405f, 0.21450691f, 0.0f, -0.3577285f, -0.6697087f, -0.65078455f, 0.0f,
    -0.18686211f, 0.7648617f, -0.61649746f, 0.0f, -0.65416974f, 0.3967915f, 0.64390874f, 0.0f,
    0.699334f, -0.6164538f, 0.36182392f, 0.0f, -0.15466657f, 0.6291284f, 0.7617583f, 0.0f,
    -0.6841613f, -0.2580482f, -0.68215424f, 0.0f, 0.5383981f, 0.4258655f, 0.727163f, 0.0f,
    -0.5026988f, -0.7939833f, -0.3418837f, 0.0f, 0.32029718f, 0.28344154f, 0.9039196f, 0.0f,
    0.86832273f, -3.7626564e-4f, -0.49599952f, 0.0f, 0.79112005f, -0.085110456f, 0.60571057f, 0.0f,
    -0.04011016f, -0.43972486f, 0.8972364f, 0.0f, 0.914512f, 0.35793462f, -0.18854876f, 0.0f,
    -0.96120393f, -0.27564842f, 0.010246669f, 0.0f, 0.65103614f, -0.28777993f, -0.70237786f, 0.0f,
    -0.20417863f, 0.73652375f, 0.6448596f, 0.0f, -0.7718264f, 0.37906268f, 0.5104856f, 0.0f,
    -0.30600828f, -0.7692988f, 0.56083715f, 0.0f, 0.45400733f, -0.5024843f, 0.73578995f, 0.0f,
    0.48167956f, 0.6021208f, -0.636738f, 0.0f, 0.69619805f, -0.32221973f, 0.6414692f, 0.0f,
    -0.65321606f, -0.6781149f, 0.33685157f, 0.0f, 0.50893015f, -0.61546624f, -0.60182345f, 0.0f,
    -0.16359198f, -0.9133605f, -0.37284088f, 0.0f, 0.5240802f, -0.8437664f, 0.11575059f, 0.0f,
    0.5902587f, 0.4983818f, -0.63498837f, 0.0f, 0.5863228f, 0.49476475f, 0.6414308f, 0.0f,
    0.6779335f, 0.23413453f, 0.6968409f, 0.0f, 0.7177054f, -0.68589795f, 0.12017863f, 0.0f,
    -0.532882f, -0.5205125f, 0.6671608f, 0.0f, -0.8654874f, -0.07007271f, -0.4960054f, 0.0f,
    -0.286181f, 0.79520893f, 0.53454953f, 0.0f, -0.048495296f, 0.98108363f, -0.18741156f, 0.0f,
    -0.63585216f, 0.60583484f, 0.47818002f, 0.0f, 0.62547946f, -0.28616196f, 0.72586966f, 0.0f,
    -0.258526f, 0.50619495f, -0.8227582f, 0.0f, 0.021363068f, 0.50640166f, -0.862033f, 0.0f,
    0.20011178f, 0.85992634f, 0.46955505f, 0.0f, 0.47435614f, 0.6014985f, -0.6427953f, 0.0f,
    0.6622994f, -0.52024746f, -0.539168f, 0.0f, 0.08084973f, -0.65327203f, 0.7527941f, 0.0f,
    -0.6893687f, 0.059286036f, 0.7219805f, 0.0f, -0.11218871f, -0.96731853f, 0.22739525f, 0.0f,
    0.7344116f, 0.59796685f, -0.3210533f, 0.0f, 0.5789393f, -0.24888498f, 0.776457f, 0.0f,
    0.69881827f, 0.35571697f, -0.6205791f, 0.0f, -0.86368454f, -0.27487713f, -0.4224826f, 0.0f,
    -0.4247028f, -0.46408808f, 0.77733505f, 0.0f, 0.5257723f, -0.84270173f, 0.11583299f, 0.0f,
    0.93438303f, 0.31630248f, -0.16395439f, 0.0f, -0.10168364f, -0.8057303f, -0.58348876f, 0.0f,
    -0.6529239f, 0.50602126f, -0.5635893f, 0.0f, -0.24652861f, -0.9668206f, -0.06694497f, 0.0f,
    -0.9776897f, -0.20992506f, -0.0073688254f, 0.0f, 0.7736893f, 0.57342446f, 0.2694238f, 0.0f,
    -0.6095088f, 0.4995679f, 0.6155737f, 0.0f, 0.5794535f, 0.7434547f, 0.33392924f, 0.0f,
    -0.8226211f, 0.081425816f, 0.56272936f, 0.0f, -0.51038545f, 0.47036678f, 0.719904f, 0.0f,
    -0.5764972f, -0.072316565f, -0.81389266f, 0.0f, 0.7250629f, 0.39499715f, -0.56414634f, 0.0f,
    -0.1525424f, 0.48608407f, -0.8604958f, 0.0f, -0.55509764f, -0.49578208f, 0.6678823f, 0.0f,
    -0.18836144f, 0.91458696f, 0.35784173f, 0.0f, 0.76255566f, -0.54144084f, -0.35404897f, 0.0f,
    -0.5870232f, -0.3226498f, -0.7424964f, 0.0f, 0.30511242f, 0.2262544f, -0.9250488f, 0.0f,
    0.63795763f, 0.57724243f, -0.50970703f, 0.0f, -0.5966776f, 0.14548524f, -0.7891831f, 0.0f,
    -0.65833056f, 0.65554875f, -0.36994147f, 0.0f, 0.74348927f, 0.23510846f, 0.6260573f, 0.0f,
    0.5562114f, 0.82643604f, -0.08736329f, 0.0f, -0.302894f, -0.8251527f, 0.47684193f, 0.0f,
    0.11293438f, -0.9858884f, -0.123571075f, 0.0f, 0.5937653f, -0.5896814f, 0.5474657f, 0.0f,
    0.6757964f, -0.58357584f, -0.45026484f, 0.0f, 0.7242303f, -0.11527198f, 0.67985505f, 0.0f,
    -0.9511914f, 0.0753624f, -0.29925808f, 0.0f, 0.2539471f, -0.18863393f, 0.9486454f, 0.0f,
    0.5714336f, -0.16794509f, -0.8032796f, 0.0f, -0.06778235f, 0.39782694f, 0.9149532f, 0.0f,
    0.6074973f, 0.73306f, -0.30589226f, 0.0f, -0.54354787f, 0.16758224f, 0.8224791f, 0.0f,
    -0.5876678f, -0.3380045f, -0.7351187f, 0.0f, -0.79675627f, 0.040978227f, -0.60290986f, 0.0f,
    -0.19963509f, 0.8706295f, 0.4496111f, 0.0f, -0.027876602f, -0.91062325f, -0.4122962f, 0.0f,
    -0.7797626f, -0.6257635f, 0.019757755f, 0.0f, -0.5211233f, 0.74016446f, -0.42495546f, 0.0f,
    0.8575425f, 0.4053273f, -0.31675017f, 0.0f, 0.10452233f, 0.8390196f, -0.53396744f, 0.0f,
    0.3501823f, 0.9242524f, -0.15208502f, 0.0f, 0.19878499f, 0.076476134f, 0.9770547f, 0.0f,
    0.78459966f, 0.6066257f, -0.12809642f, 0.0f, 0.09006737f, -0.97509897f, -0.20265691f, 0.0f,
    -0.82743436f, -0.54229957f, 0.14582036f, 0.0f, -0.34857976f, -0.41580227f, 0.8400004f, 0.0f,
    -0.2471779f, -0.730482f, -0.6366311f, 0.0f, -0.3700155f, 0.8577948f, 0.35675845f, 0.0f,
    0.59133947f, -0.54831195f, -0.59133035f, 0.0f, 0.120487355f, -0.7626472f, -0.6354935f, 0.0f,
    0.6169593f, 0.03079648f, 0.7863923f, 0.0f, 0.12581569f, -0.664083f, -0.73699677f, 0.0f,
    -0.6477565f, -0.17401473f, -0.74170774f, 0.0f, 0.6217889f, -0.7804431f, -0.06547655f, 0.0f,
    0.6589943f, -0.6096988f, 0.44044736f, 0.0f, -0.26898375f, -0.6732403f, -0.68876356f, 0.0f,
    -0.38497752f, 0.56765425f, 0.7277094f, 0.0f, 0.57544446f, 0.81104714f, -0.10519635f, 0.0f,
    0.91415936f, 0.3832948f, 0.13190056f, 0.0f, -0.10792532f, 0.9245494f, 0.36545935f, 0.0f,
    0.3779771f, 0.30431488f, 0.87437165f, 0.0f, -0.21428852f, -0.8259286f, 0.5214617f, 0.0f,
    0.58025444f, 0.41480985f, -0.7008834f, 0.0f, -0.19826609f, 0.85671616f, -0.47615966f, 0.0f,
    -0.033815537f, 0.37731808f, -0.9254661f, 0.0f, -0.68679225f, -0.6656598f, 0.29191336f, 0.0f,
    0.7731743f, -0.28757936f, -0.565243f, 0.0f, -0.09655942f, 0.91937083f, -0.3813575f, 0.0f,
    0.27157024f, -0.957791f, -0.09426606f, 0.0f, 0.24510157f, -0.6917999f, -0.6792188f, 0.0f,
    0.97770077f, -0.17538553f, 0.115503654f, 0.0f, -0.522474f, 0.8521607f, 0.029036159f, 0.0f,
    -0.77348804f, -0.52612925f, 0.35341796f, 0.0f, -0.71344924f, -0.26954725f, 0.6467878f, 0.0f,
    0.16440372f, 0.5105846f, -0.84396374f, 0.0f, 0.6494636f, 0.055856112f, 0.7583384f, 0.0f,
    -0.4711971f, 0.50172806f, -0.7254256f, 0.0f, -0.63357645f, -0.23816863f, -0.7361091f, 0.0f,
    -0.9021533f, -0.2709478f, -0.33571818f, 0.0f, -0.3793711f, 0.8722581f, 0.3086152f, 0.0f,
    -0.68555987f, -0.32501432f, 0.6514394f, 0.0f, 0.29009423f, -0.7799058f, -0.5546101f, 0.0f,
    -0.20983194f, 0.8503707f, 0.48253515f, 0.0f, -0.45926037f, 0.6598504f, -0.5947077f, 0.0f,
    0.87159455f, 0.09616365f, -0.48070312f, 0.0f, -0.6776666f, 0.71185046f, -0.1844907f, 0.0f,
    0.7044378f, 0.3124276f, 0.637304f, 0.0f, -0.7052319f, -0.24010932f, -0.6670798f, 0.0f,
    0.081921004f, -0.72073364f, -0.68835455f, 0.0f, -0.6993681f, -0.5875763f, -0.4069869f, 0.0f,
    -0.12814544f, 0.6419896f, 0.75592864f, 0.0f, -0.6337388f, -0.67854714f, -0.3714147f, 0.0f,
    0.5565052f, -0.21688876f, -0.8020357f, 0.0f, -0.57915545f, 0.7244372f, -0.3738579f, 0.0f,
    0.11757791f, -0.7096451f, 0.69467926f, 0.0f, -0.613462f, 0.13236311f, 0.7785528f, 0.0f,
    0.69846356f, -0.029805163f, -0.7150247f, 0.0f, 0.83180827f, -0.3930172f, 0.39195976f, 0.0f,
    0.14695764f, 0.055416517f, -0.98758924f, 0.0f, 0.70886856f, -0.2690504f, 0.65201014f, 0.0f,
    0.27260533f, 0.67369765f, -0.68688995f, 0.0f, -0.65912956f, 0.30354586f, -0.68804663f, 0.0f,
    0.48151314f, -0.752827f, 0.4487723f, 0.0f, 0.943001f, 0.16756473f, -0.28752613f, 0.0f,
    0.43480295f, 0.7695305f, -0.46772778f, 0.0f, 0.39319962f, 0.5944736f, 0.70142365f, 0.0f,
    0.72543365f, -0.60392565f, 0.33018148f, 0.0f, 0.75902355f, -0.6506083f, 0.024333132f, 0.0f,
    -0.8552769f, -0.3430043f, 0.38839358f, 0.0f, -0.6139747f, 0.6981725f, 0.36822575f, 0.0f,
    -0.74659055f, -0.575201f, 0.33428493f, 0.0f, 0.5730066f, 0.8105555f, -0.12109168f, 0.0f,
    -0.92258775f, -0.3475211f, -0.16751404f, 0.0f, -0.71058166f, -0.47196922f, -0.5218417f, 0.0f,
    -0.0856461f, 0.35830015f, 0.9296697f, 0.0f, -0.8279698f, -0.2043157f, 0.5222271f, 0.0f,
    0.42794403f, 0.278166f, 0.8599346f, 0.0f, 0.539908f, -0.78571206f, -0.3019204f, 0.0f,
    0.5678404f, -0.5495414f, -0.61283076f, 0.0f, -0.9896071f, 0.13656391f, -0.045034185f, 0.0f,
    -0.6154343f, -0.64408755f, 0.45430374f, 0.0f, 0.10742044f, -0.79463404f, 0.59750944f, 0.0f,
    -0.359545f, -0.888553f, 0.28495783f, 0.0f, -0.21804053f, 0.1529889f, 0.9638738f, 0.0f,
    -0.7277432f, -0.61640507f, -0.30072346f, 0.0f, 0.7249729f, -0.0066971947f, 0.68874484f, 0.0f,
    -0.5553659f, -0.5336586f, 0.6377908f, 0.0f, 0.5137558f, 0.79762083f, -0.316f, 0.0f,
    -0.3794025f, 0.92456084f, -0.035227515f, 0.0f, 0.82292485f, 0.27453658f, -0.49741766f, 0.0f,
    -0.5404114f, 0.60911417f, 0.5804614f, 0.0f, 0.8036582f, -0.27030295f, 0.5301602f, 0.0f,
    0.60443187f, 0.68329686f, 0.40959433f, 0.0f, 0.06389989f, 0.96582085f, -0.2512108f, 0.0f,
    0.10871133f, 0.74024713f, -0.6634878f, 0.0f, -0.7134277f, -0.6926784f, 0.10591285f, 0.0f,
    0.64588976f, -0.57245487f, -0.50509584f, 0.0f, -0.6553931f, 0.73814714f, 0.15999562f, 0.0f,
    0.39109614f, 0.91888714f, -0.05186756f, 0.0f, -0.48790225f, -0.5904377f, 0.64291114f, 0.0f,
    0.601479f, 0.77074414f, -0.21018201f, 0.0f, -0.5677173f, 0.7511361f, 0.33688518f, 0.0f,
    0.7858574f, 0.22667466f, 0.5753667f, 0.0f, -0.45203456f, -0.6042227f, -0.65618575f, 0.0f,
    0.0022721163f, 0.4132844f, -0.9105992f, 0.0f, -0.58157516f, -0.5162926f, 0.6286591f, 0.0f,
    -0.03703705f, 0.8273786f, 0.5604221f, 0.0f, -0.51196927f, 0.79535437f, -0.324498f, 0.0f,
    -0.26824173f, -0.957229f, -0.10843876f, 0.0f, -0.23224828f, -0.9679131f, -0.09594243f, 0.0f,
    0.3554329f, -0.8881506f, 0.29130062f, 0.0f, 0.73465204f, -0.4371373f, 0.5188423f, 0.0f,
    0.998512f, 0.046590112f, -0.028339446f, 0.0f, -0.37276876f, -0.9082481f, 0.19007573f, 0.0f,
    0.9173738f, -0.3483642f, 0.19252984f, 0.0f, 0.2714911f, 0.41475296f, -0.86848867f, 0.0f,
    0.5131763f, -0.71163344f, 0.4798207f, 0.0f, -0.87373537f, 0.18886992f, -0.44823506f, 0.0f,
    0.84600437f, -0.3725218f, 0.38145f, 0.0f, 0.89787275f, -0.17802091f, -0.40265754f, 0.0f,
    0.21780656f, -0.9698323f, -0.10947895f, 0.0f, -0.15180314f, -0.7788918f, -0.6085091f, 0.0f,
    -0.2600385f, -0.4755398f, -0.840382f, 0.0f, 0.5723135f, -0.7474341f, -0.33734185f, 0.0f,
    -0.7174141f, 0.16990171f, -0.67561114f, 0.0f, -0.6841808f, 0.021457076f, -0.72899675f, 0.0f,
    -0.2007448f, 0.06555606f, -0.9774477f, 0.0f, -0.11488037f, -0.8044887f, 0.5827524f, 0.0f,
    -0.787035f, 0.03447489f, 0.6159443f, 0.0f, -0.20155965f, 0.68598723f, 0.69913894f, 0.0f,
    -0.085810825f, -0.10920836f, -0.99030805f, 0.0f, 0.5532693f, 0.73252505f, -0.39661077f, 0.0f,
    -0.18424894f, -0.9777375f, -0.100407675f, 0.0f, 0.07754738f, -0.9111506f, 0.40471104f, 0.0f,
    0.13998385f, 0.7601631f, -0.63447344f, 0.0f, 0.44844192f, -0.84528923f, 0.29049253f, 0.0f,
};

// ---- Utilities (NoiseUtils) ----

float fnlFastMin(float a, float b)
{
    return a < b ? a : b;
}

float fnlFastMax(float a, float b)
{
    return a > b ? a : b;
}

float fnlFastAbs(float f)
{
    return f < 0 ? -f : f;
}

float fnlLerp(float a, float b, float t)
{
    return a + t * (b - a);
}

float fnlInterpHermite(float t)
{
    return t * t * (3 - 2 * t);
}

float fnlInterpQuintic(float t)
{
    return t * t * t * (t * (t * 6 - 15) + 10);
}

float fnlCubicLerp(float a, float b, float c, float d, float t)
{
    float p = (d - c) - (a - b);
    return t * t * t * p + t * t * ((a - b) - p) + t * (c - a) + b;
}

float fnlPingPong(float t)
{
    t -= float(int(t * 0.5f) * 2);
    return t < 1 ? t : 2 - t;
}

// NoiseUtils.roundLattice: the nearest lattice point, half-way ties away from zero.
int fnlRoundLattice(float coordinate)
{
    int whole = int(coordinate);
    float fraction = coordinate - float(whole);
    if (fraction >= 0.5f)
    {
        return whole + 1;
    }
    if (fraction <= -0.5f)
    {
        return whole - 1;
    }
    return whole;
}

int fnlHash2(int seed, int xPrimed, int yPrimed)
{
    int hash = seed ^ xPrimed ^ yPrimed;
    hash *= FNL_HASH_MULTIPLIER;
    return hash;
}

int fnlHash3(int seed, int xPrimed, int yPrimed, int zPrimed)
{
    int hash = seed ^ xPrimed ^ yPrimed ^ zPrimed;
    hash *= FNL_HASH_MULTIPLIER;
    return hash;
}

float fnlValCoord2(int seed, int xPrimed, int yPrimed)
{
    int hash = fnlHash2(seed, xPrimed, yPrimed);
    hash *= hash;
    hash ^= hash << 19;
    return float(hash) * FNL_INV_2_31;
}

float fnlValCoord3(int seed, int xPrimed, int yPrimed, int zPrimed)
{
    int hash = fnlHash3(seed, xPrimed, yPrimed, zPrimed);
    hash *= hash;
    hash ^= hash << 19;
    return float(hash) * FNL_INV_2_31;
}

float fnlGradCoord2(int seed, int xPrimed, int yPrimed, float xd, float yd)
{
    int hash = fnlHash2(seed, xPrimed, yPrimed);
    hash ^= hash >> 15;
    hash &= 127 << 1;
    float xg = FNL_GRADIENTS_2D[hash];
    float yg = FNL_GRADIENTS_2D[hash | 1];
    return xd * xg + yd * yg;
}

float fnlGradCoord3(int seed, int xPrimed, int yPrimed, int zPrimed, float xd, float yd, float zd)
{
    int hash = fnlHash3(seed, xPrimed, yPrimed, zPrimed);
    hash ^= hash >> 15;
    hash &= 63 << 2;
    float xg = FNL_GRADIENTS_3D[hash];
    float yg = FNL_GRADIENTS_3D[hash | 1];
    float zg = FNL_GRADIENTS_3D[hash | 2];
    return xd * xg + yd * yg + zd * zg;
}

// ---- OpenSimplex2 and OpenSimplex2S (SimplexNoiseGen) ----

float fnlSingleSimplex2D(int seed, float x, float y)
{
    float cellX = floor(x);
    float cellY = floor(y);
    int i = int(cellX);
    int j = int(cellY);
    float xi = x - cellX;
    float yi = y - cellY;

    float t = (xi + yi) * FNL_G2;
    float x0 = xi - t;
    float y0 = yi - t;

    i *= FNL_PRIME_X;
    j *= FNL_PRIME_Y;

    float n0, n1, n2;

    float a = 0.5f - x0 * x0 - y0 * y0;
    if (a <= 0)
    {
        n0 = 0;
    }
    else
    {
        n0 = (a * a) * (a * a) * fnlGradCoord2(seed, i, j, x0, y0);
    }

    float c = FNL_SIMPLEX_C_T * t + (FNL_SIMPLEX_C_K + a);
    if (c <= 0)
    {
        n2 = 0;
    }
    else
    {
        float x2 = x0 + FNL_2G2_MINUS_1;
        float y2 = y0 + FNL_2G2_MINUS_1;
        n2 = (c * c) * (c * c) * fnlGradCoord2(seed, i + FNL_PRIME_X, j + FNL_PRIME_Y, x2, y2);
    }

    if (y0 > x0)
    {
        float x1 = x0 + FNL_G2;
        float y1 = y0 + FNL_G2_MINUS_1;
        float b = 0.5f - x1 * x1 - y1 * y1;
        if (b <= 0)
        {
            n1 = 0;
        }
        else
        {
            n1 = (b * b) * (b * b) * fnlGradCoord2(seed, i, j + FNL_PRIME_Y, x1, y1);
        }
    }
    else
    {
        float x1 = x0 + FNL_G2_MINUS_1;
        float y1 = y0 + FNL_G2;
        float b = 0.5f - x1 * x1 - y1 * y1;
        if (b <= 0)
        {
            n1 = 0;
        }
        else
        {
            n1 = (b * b) * (b * b) * fnlGradCoord2(seed, i + FNL_PRIME_X, j, x1, y1);
        }
    }

    return (n0 + n1 + n2) * FNL_SCALE_OPENSIMPLEX2_2D;
}

float fnlSingleOpenSimplex2_3D(int seed, float x, float y, float z)
{
    int i = fnlRoundLattice(x);
    int j = fnlRoundLattice(y);
    int k = fnlRoundLattice(z);
    float x0 = x - float(i);
    float y0 = y - float(j);
    float z0 = z - float(k);

    int xNSign = int(-1.0f - x0) | 1;
    int yNSign = int(-1.0f - y0) | 1;
    int zNSign = int(-1.0f - z0) | 1;

    float ax0 = float(xNSign) * -x0;
    float ay0 = float(yNSign) * -y0;
    float az0 = float(zNSign) * -z0;

    i *= FNL_PRIME_X;
    j *= FNL_PRIME_Y;
    k *= FNL_PRIME_Z;

    float value = 0;
    float a = (0.6f - x0 * x0) - (y0 * y0 + z0 * z0);

    [ForceUnroll]
    for (int l = 0; l < 2; l++)
    {
        if (a > 0)
        {
            value += (a * a) * (a * a) * fnlGradCoord3(seed, i, j, k, x0, y0, z0);
        }

        if (ax0 >= ay0 && ax0 >= az0)
        {
            float b = a + ax0 + ax0;
            if (b > 1)
            {
                b -= 1;
                value += (b * b) * (b * b)
                    * fnlGradCoord3(seed, i - xNSign * FNL_PRIME_X, j, k, x0 + float(xNSign), y0, z0);
            }
        }
        else if (ay0 > ax0 && ay0 >= az0)
        {
            float b = a + ay0 + ay0;
            if (b > 1)
            {
                b -= 1;
                value += (b * b) * (b * b)
                    * fnlGradCoord3(seed, i, j - yNSign * FNL_PRIME_Y, k, x0, y0 + float(yNSign), z0);
            }
        }
        else
        {
            float b = a + az0 + az0;
            if (b > 1)
            {
                b -= 1;
                value += (b * b) * (b * b)
                    * fnlGradCoord3(seed, i, j, k - zNSign * FNL_PRIME_Z, x0, y0, z0 + float(zNSign));
            }
        }

        // Java breaks here on the second pass; a guard keeps the unrolled loop free of break.
        if (l == 0)
        {
            ax0 = 0.5f - ax0;
            ay0 = 0.5f - ay0;
            az0 = 0.5f - az0;

            x0 = float(xNSign) * ax0;
            y0 = float(yNSign) * ay0;
            z0 = float(zNSign) * az0;

            a += (0.75f - ax0) - (ay0 + az0);

            i += (xNSign >> 1) & FNL_PRIME_X;
            j += (yNSign >> 1) & FNL_PRIME_Y;
            k += (zNSign >> 1) & FNL_PRIME_Z;

            xNSign = -xNSign;
            yNSign = -yNSign;
            zNSign = -zNSign;

            seed = ~seed;
        }
    }

    return value * FNL_SCALE_OPENSIMPLEX2_3D;
}

float fnlSingleOpenSimplex2S2D(int seed, float x, float y)
{
    float cellX = floor(x);
    float cellY = floor(y);
    int i = int(cellX);
    int j = int(cellY);
    float xi = x - cellX;
    float yi = y - cellY;

    i *= FNL_PRIME_X;
    j *= FNL_PRIME_Y;
    int i1 = i + FNL_PRIME_X;
    int j1 = j + FNL_PRIME_Y;

    float t = (xi + yi) * FNL_G2;
    float x0 = xi - t;
    float y0 = yi - t;

    float a0 = FNL_TWO_THIRDS - x0 * x0 - y0 * y0;
    float value = (a0 * a0) * (a0 * a0) * fnlGradCoord2(seed, i, j, x0, y0);

    float a1 = FNL_SIMPLEX_C_T * t + (FNL_SIMPLEX_C_K + a0);
    float x1 = x0 - FNL_1_MINUS_2G2;
    float y1 = y0 - FNL_1_MINUS_2G2;
    value += (a1 * a1) * (a1 * a1) * fnlGradCoord2(seed, i1, j1, x1, y1);

    float xmyi = xi - yi;
    if (t > FNL_G2)
    {
        if (xi + xmyi > 1)
        {
            float x2 = x0 + FNL_3G2_MINUS_2;
            float y2 = y0 + FNL_3G2_MINUS_1;
            float a2 = FNL_TWO_THIRDS - x2 * x2 - y2 * y2;
            if (a2 > 0)
            {
                value += (a2 * a2) * (a2 * a2) * fnlGradCoord2(seed, i + (FNL_PRIME_X << 1), j + FNL_PRIME_Y, x2, y2);
            }
        }
        else
        {
            float x2 = x0 + FNL_G2;
            float y2 = y0 + FNL_G2_MINUS_1;
            float a2 = FNL_TWO_THIRDS - x2 * x2 - y2 * y2;
            if (a2 > 0)
            {
                value += (a2 * a2) * (a2 * a2) * fnlGradCoord2(seed, i, j + FNL_PRIME_Y, x2, y2);
            }
        }

        if (yi - xmyi > 1)
        {
            float x3 = x0 + FNL_3G2_MINUS_1;
            float y3 = y0 + FNL_3G2_MINUS_2;
            float a3 = FNL_TWO_THIRDS - x3 * x3 - y3 * y3;
            if (a3 > 0)
            {
                value += (a3 * a3) * (a3 * a3) * fnlGradCoord2(seed, i + FNL_PRIME_X, j + (FNL_PRIME_Y << 1), x3, y3);
            }
        }
        else
        {
            float x3 = x0 + FNL_G2_MINUS_1;
            float y3 = y0 + FNL_G2;
            float a3 = FNL_TWO_THIRDS - x3 * x3 - y3 * y3;
            if (a3 > 0)
            {
                value += (a3 * a3) * (a3 * a3) * fnlGradCoord2(seed, i + FNL_PRIME_X, j, x3, y3);
            }
        }
    }
    else
    {
        if (xi + xmyi < 0)
        {
            float x2 = x0 + FNL_1_MINUS_G2;
            float y2 = y0 - FNL_G2;
            float a2 = FNL_TWO_THIRDS - x2 * x2 - y2 * y2;
            if (a2 > 0)
            {
                value += (a2 * a2) * (a2 * a2) * fnlGradCoord2(seed, i - FNL_PRIME_X, j, x2, y2);
            }
        }
        else
        {
            float x2 = x0 + FNL_G2_MINUS_1;
            float y2 = y0 + FNL_G2;
            float a2 = FNL_TWO_THIRDS - x2 * x2 - y2 * y2;
            if (a2 > 0)
            {
                value += (a2 * a2) * (a2 * a2) * fnlGradCoord2(seed, i + FNL_PRIME_X, j, x2, y2);
            }
        }

        if (yi < xmyi)
        {
            float x2 = x0 - FNL_G2;
            float y2 = y0 - FNL_G2_MINUS_1;
            float a2 = FNL_TWO_THIRDS - x2 * x2 - y2 * y2;
            if (a2 > 0)
            {
                value += (a2 * a2) * (a2 * a2) * fnlGradCoord2(seed, i, j - FNL_PRIME_Y, x2, y2);
            }
        }
        else
        {
            float x2 = x0 + FNL_G2;
            float y2 = y0 + FNL_G2_MINUS_1;
            float a2 = FNL_TWO_THIRDS - x2 * x2 - y2 * y2;
            if (a2 > 0)
            {
                value += (a2 * a2) * (a2 * a2) * fnlGradCoord2(seed, i, j + FNL_PRIME_Y, x2, y2);
            }
        }
    }

    return value * FNL_SCALE_OPENSIMPLEX2S_2D;
}

float fnlSingleOpenSimplex2S3D(int seed, float x, float y, float z)
{
    float cellX = floor(x);
    float cellY = floor(y);
    float cellZ = floor(z);
    int i = int(cellX);
    int j = int(cellY);
    int k = int(cellZ);
    float xi = x - cellX;
    float yi = y - cellY;
    float zi = z - cellZ;

    i *= FNL_PRIME_X;
    j *= FNL_PRIME_Y;
    k *= FNL_PRIME_Z;
    int seed2 = seed + 1293373;

    int xNMask = int(-0.5f - xi);
    int yNMask = int(-0.5f - yi);
    int zNMask = int(-0.5f - zi);

    float x0 = xi + float(xNMask);
    float y0 = yi + float(yNMask);
    float z0 = zi + float(zNMask);
    float a0 = 0.75f - x0 * x0 - y0 * y0 - z0 * z0;
    float value = (a0 * a0) * (a0 * a0) * fnlGradCoord3(seed,
            i + (xNMask & FNL_PRIME_X), j + (yNMask & FNL_PRIME_Y), k + (zNMask & FNL_PRIME_Z), x0, y0, z0);

    float x1 = xi - 0.5f;
    float y1 = yi - 0.5f;
    float z1 = zi - 0.5f;
    float a1 = 0.75f - x1 * x1 - y1 * y1 - z1 * z1;
    value += (a1 * a1) * (a1 * a1) * fnlGradCoord3(seed2,
            i + FNL_PRIME_X, j + FNL_PRIME_Y, k + FNL_PRIME_Z, x1, y1, z1);

    float xAFlipMask0 = float((xNMask | 1) << 1) * x1;
    float yAFlipMask0 = float((yNMask | 1) << 1) * y1;
    float zAFlipMask0 = float((zNMask | 1) << 1) * z1;
    float xAFlipMask1 = float(-2 - (xNMask << 2)) * x1 - 1.0f;
    float yAFlipMask1 = float(-2 - (yNMask << 2)) * y1 - 1.0f;
    float zAFlipMask1 = float(-2 - (zNMask << 2)) * z1 - 1.0f;

    bool skip5 = false;
    float a2 = xAFlipMask0 + a0;
    if (a2 > 0)
    {
        float x2 = x0 - float(xNMask | 1);
        float y2 = y0;
        float z2 = z0;
        value += (a2 * a2) * (a2 * a2) * fnlGradCoord3(seed,
                i + (~xNMask & FNL_PRIME_X), j + (yNMask & FNL_PRIME_Y), k + (zNMask & FNL_PRIME_Z), x2, y2, z2);
    }
    else
    {
        float a3 = yAFlipMask0 + zAFlipMask0 + a0;
        if (a3 > 0)
        {
            float x3 = x0;
            float y3 = y0 - float(yNMask | 1);
            float z3 = z0 - float(zNMask | 1);
            value += (a3 * a3) * (a3 * a3) * fnlGradCoord3(seed,
                    i + (xNMask & FNL_PRIME_X), j + (~yNMask & FNL_PRIME_Y), k + (~zNMask & FNL_PRIME_Z), x3, y3, z3);
        }

        float a4 = xAFlipMask1 + a1;
        if (a4 > 0)
        {
            float x4 = float(xNMask | 1) + x1;
            float y4 = y1;
            float z4 = z1;
            value += (a4 * a4) * (a4 * a4) * fnlGradCoord3(seed2,
                    i + (xNMask & (FNL_PRIME_X * 2)), j + FNL_PRIME_Y, k + FNL_PRIME_Z, x4, y4, z4);
            skip5 = true;
        }
    }

    bool skip9 = false;
    float a6 = yAFlipMask0 + a0;
    if (a6 > 0)
    {
        float x6 = x0;
        float y6 = y0 - float(yNMask | 1);
        float z6 = z0;
        value += (a6 * a6) * (a6 * a6) * fnlGradCoord3(seed,
                i + (xNMask & FNL_PRIME_X), j + (~yNMask & FNL_PRIME_Y), k + (zNMask & FNL_PRIME_Z), x6, y6, z6);
    }
    else
    {
        float a7 = xAFlipMask0 + zAFlipMask0 + a0;
        if (a7 > 0)
        {
            float x7 = x0 - float(xNMask | 1);
            float y7 = y0;
            float z7 = z0 - float(zNMask | 1);
            value += (a7 * a7) * (a7 * a7) * fnlGradCoord3(seed,
                    i + (~xNMask & FNL_PRIME_X), j + (yNMask & FNL_PRIME_Y), k + (~zNMask & FNL_PRIME_Z), x7, y7, z7);
        }

        float a8 = yAFlipMask1 + a1;
        if (a8 > 0)
        {
            float x8 = x1;
            float y8 = float(yNMask | 1) + y1;
            float z8 = z1;
            value += (a8 * a8) * (a8 * a8) * fnlGradCoord3(seed2,
                    i + FNL_PRIME_X, j + (yNMask & (FNL_PRIME_Y << 1)), k + FNL_PRIME_Z, x8, y8, z8);
            skip9 = true;
        }
    }

    bool skipD = false;
    float aA = zAFlipMask0 + a0;
    if (aA > 0)
    {
        float xA = x0;
        float yA = y0;
        float zA = z0 - float(zNMask | 1);
        value += (aA * aA) * (aA * aA) * fnlGradCoord3(seed,
                i + (xNMask & FNL_PRIME_X), j + (yNMask & FNL_PRIME_Y), k + (~zNMask & FNL_PRIME_Z), xA, yA, zA);
    }
    else
    {
        float aB = xAFlipMask0 + yAFlipMask0 + a0;
        if (aB > 0)
        {
            float xB = x0 - float(xNMask | 1);
            float yB = y0 - float(yNMask | 1);
            float zB = z0;
            value += (aB * aB) * (aB * aB) * fnlGradCoord3(seed,
                    i + (~xNMask & FNL_PRIME_X), j + (~yNMask & FNL_PRIME_Y), k + (zNMask & FNL_PRIME_Z), xB, yB, zB);
        }

        float aC = zAFlipMask1 + a1;
        if (aC > 0)
        {
            float xC = x1;
            float yC = y1;
            float zC = float(zNMask | 1) + z1;
            value += (aC * aC) * (aC * aC) * fnlGradCoord3(seed2,
                    i + FNL_PRIME_X, j + FNL_PRIME_Y, k + (zNMask & (FNL_PRIME_Z << 1)), xC, yC, zC);
            skipD = true;
        }
    }

    if (!skip5)
    {
        float a5 = yAFlipMask1 + zAFlipMask1 + a1;
        if (a5 > 0)
        {
            float x5 = x1;
            float y5 = float(yNMask | 1) + y1;
            float z5 = float(zNMask | 1) + z1;
            value += (a5 * a5) * (a5 * a5) * fnlGradCoord3(seed2,
                    i + FNL_PRIME_X, j + (yNMask & (FNL_PRIME_Y << 1)), k + (zNMask & (FNL_PRIME_Z << 1)), x5, y5, z5);
        }
    }

    if (!skip9)
    {
        float a9 = xAFlipMask1 + zAFlipMask1 + a1;
        if (a9 > 0)
        {
            float x9 = float(xNMask | 1) + x1;
            float y9 = y1;
            float z9 = float(zNMask | 1) + z1;
            value += (a9 * a9) * (a9 * a9) * fnlGradCoord3(seed2,
                    i + (xNMask & (FNL_PRIME_X * 2)), j + FNL_PRIME_Y, k + (zNMask & (FNL_PRIME_Z << 1)), x9, y9, z9);
        }
    }

    if (!skipD)
    {
        float aD = xAFlipMask1 + yAFlipMask1 + a1;
        if (aD > 0)
        {
            float xD = float(xNMask | 1) + x1;
            float yD = float(yNMask | 1) + y1;
            float zD = z1;
            value += (aD * aD) * (aD * aD) * fnlGradCoord3(seed2,
                    i + (xNMask & (FNL_PRIME_X << 1)), j + (yNMask & (FNL_PRIME_Y << 1)), k + FNL_PRIME_Z, xD, yD, zD);
        }
    }

    return value * FNL_SCALE_OPENSIMPLEX2S_3D;
}

// ---- Perlin (PerlinNoiseGen) ----

float fnlSinglePerlin2D(int seed, float x, float y)
{
    float cellX = floor(x);
    float cellY = floor(y);
    int x0 = int(cellX);
    int y0 = int(cellY);

    float xd0 = x - cellX;
    float yd0 = y - cellY;
    float xd1 = xd0 - 1;
    float yd1 = yd0 - 1;

    float xs = fnlInterpQuintic(xd0);
    float ys = fnlInterpQuintic(yd0);

    x0 *= FNL_PRIME_X;
    y0 *= FNL_PRIME_Y;
    int x1 = x0 + FNL_PRIME_X;
    int y1 = y0 + FNL_PRIME_Y;

    float xf0 = fnlLerp(fnlGradCoord2(seed, x0, y0, xd0, yd0), fnlGradCoord2(seed, x1, y0, xd1, yd0), xs);
    float xf1 = fnlLerp(fnlGradCoord2(seed, x0, y1, xd0, yd1), fnlGradCoord2(seed, x1, y1, xd1, yd1), xs);

    return fnlLerp(xf0, xf1, ys) * FNL_SCALE_PERLIN_2D;
}

float fnlSinglePerlin3D(int seed, float x, float y, float z)
{
    float cellX = floor(x);
    float cellY = floor(y);
    float cellZ = floor(z);
    int x0 = int(cellX);
    int y0 = int(cellY);
    int z0 = int(cellZ);

    float xd0 = x - cellX;
    float yd0 = y - cellY;
    float zd0 = z - cellZ;
    float xd1 = xd0 - 1;
    float yd1 = yd0 - 1;
    float zd1 = zd0 - 1;

    float xs = fnlInterpQuintic(xd0);
    float ys = fnlInterpQuintic(yd0);
    float zs = fnlInterpQuintic(zd0);

    x0 *= FNL_PRIME_X;
    y0 *= FNL_PRIME_Y;
    z0 *= FNL_PRIME_Z;
    int x1 = x0 + FNL_PRIME_X;
    int y1 = y0 + FNL_PRIME_Y;
    int z1 = z0 + FNL_PRIME_Z;

    float xf00 = fnlLerp(fnlGradCoord3(seed, x0, y0, z0, xd0, yd0, zd0), fnlGradCoord3(seed, x1, y0, z0, xd1, yd0, zd0), xs);
    float xf10 = fnlLerp(fnlGradCoord3(seed, x0, y1, z0, xd0, yd1, zd0), fnlGradCoord3(seed, x1, y1, z0, xd1, yd1, zd0), xs);
    float xf01 = fnlLerp(fnlGradCoord3(seed, x0, y0, z1, xd0, yd0, zd1), fnlGradCoord3(seed, x1, y0, z1, xd1, yd0, zd1), xs);
    float xf11 = fnlLerp(fnlGradCoord3(seed, x0, y1, z1, xd0, yd1, zd1), fnlGradCoord3(seed, x1, y1, z1, xd1, yd1, zd1), xs);

    float yf0 = fnlLerp(xf00, xf10, ys);
    float yf1 = fnlLerp(xf01, xf11, ys);

    return fnlLerp(yf0, yf1, zs) * FNL_SCALE_PERLIN_3D;
}

// ---- Value and ValueCubic (ValueNoiseGen) ----

float fnlSingleValue2D(int seed, float x, float y)
{
    float cellX = floor(x);
    float cellY = floor(y);
    int x0 = int(cellX);
    int y0 = int(cellY);

    float xs = fnlInterpHermite(x - cellX);
    float ys = fnlInterpHermite(y - cellY);

    x0 *= FNL_PRIME_X;
    y0 *= FNL_PRIME_Y;
    int x1 = x0 + FNL_PRIME_X;
    int y1 = y0 + FNL_PRIME_Y;

    float xf0 = fnlLerp(fnlValCoord2(seed, x0, y0), fnlValCoord2(seed, x1, y0), xs);
    float xf1 = fnlLerp(fnlValCoord2(seed, x0, y1), fnlValCoord2(seed, x1, y1), xs);

    return fnlLerp(xf0, xf1, ys);
}

float fnlSingleValue3D(int seed, float x, float y, float z)
{
    float cellX = floor(x);
    float cellY = floor(y);
    float cellZ = floor(z);
    int x0 = int(cellX);
    int y0 = int(cellY);
    int z0 = int(cellZ);

    float xs = fnlInterpHermite(x - cellX);
    float ys = fnlInterpHermite(y - cellY);
    float zs = fnlInterpHermite(z - cellZ);

    x0 *= FNL_PRIME_X;
    y0 *= FNL_PRIME_Y;
    z0 *= FNL_PRIME_Z;
    int x1 = x0 + FNL_PRIME_X;
    int y1 = y0 + FNL_PRIME_Y;
    int z1 = z0 + FNL_PRIME_Z;

    float xf00 = fnlLerp(fnlValCoord3(seed, x0, y0, z0), fnlValCoord3(seed, x1, y0, z0), xs);
    float xf10 = fnlLerp(fnlValCoord3(seed, x0, y1, z0), fnlValCoord3(seed, x1, y1, z0), xs);
    float xf01 = fnlLerp(fnlValCoord3(seed, x0, y0, z1), fnlValCoord3(seed, x1, y0, z1), xs);
    float xf11 = fnlLerp(fnlValCoord3(seed, x0, y1, z1), fnlValCoord3(seed, x1, y1, z1), xs);

    float yf0 = fnlLerp(xf00, xf10, ys);
    float yf1 = fnlLerp(xf01, xf11, ys);

    return fnlLerp(yf0, yf1, zs);
}

// One row of four values along x, cubically interpolated.
float fnlValueCubicRow2(int seed, int x0, int x1, int x2, int x3, int y, float xs)
{
    return fnlCubicLerp(fnlValCoord2(seed, x0, y), fnlValCoord2(seed, x1, y), fnlValCoord2(seed, x2, y),
            fnlValCoord2(seed, x3, y), xs);
}

float fnlValueCubicRow3(int seed, int x0, int x1, int x2, int x3, int y, int z, float xs)
{
    return fnlCubicLerp(fnlValCoord3(seed, x0, y, z), fnlValCoord3(seed, x1, y, z), fnlValCoord3(seed, x2, y, z),
            fnlValCoord3(seed, x3, y, z), xs);
}

float fnlValueCubicPlane3(int seed, int x0, int x1, int x2, int x3, int y0, int y1, int y2, int y3, int z,
        float xs, float ys)
{
    return fnlCubicLerp(
            fnlValueCubicRow3(seed, x0, x1, x2, x3, y0, z, xs),
            fnlValueCubicRow3(seed, x0, x1, x2, x3, y1, z, xs),
            fnlValueCubicRow3(seed, x0, x1, x2, x3, y2, z, xs),
            fnlValueCubicRow3(seed, x0, x1, x2, x3, y3, z, xs),
            ys);
}

float fnlSingleValueCubic2D(int seed, float x, float y)
{
    float cellX = floor(x);
    float cellY = floor(y);
    int x1 = int(cellX);
    int y1 = int(cellY);

    float xs = x - cellX;
    float ys = y - cellY;

    x1 *= FNL_PRIME_X;
    y1 *= FNL_PRIME_Y;
    int x0 = x1 - FNL_PRIME_X;
    int y0 = y1 - FNL_PRIME_Y;
    int x2 = x1 + FNL_PRIME_X;
    int y2 = y1 + FNL_PRIME_Y;
    int x3 = x1 + (FNL_PRIME_X << 1);
    int y3 = y1 + (FNL_PRIME_Y << 1);

    return fnlCubicLerp(
            fnlValueCubicRow2(seed, x0, x1, x2, x3, y0, xs),
            fnlValueCubicRow2(seed, x0, x1, x2, x3, y1, xs),
            fnlValueCubicRow2(seed, x0, x1, x2, x3, y2, xs),
            fnlValueCubicRow2(seed, x0, x1, x2, x3, y3, xs),
            ys) * FNL_SCALE_VALUE_CUBIC_2D;
}

float fnlSingleValueCubic3D(int seed, float x, float y, float z)
{
    float cellX = floor(x);
    float cellY = floor(y);
    float cellZ = floor(z);
    int x1 = int(cellX);
    int y1 = int(cellY);
    int z1 = int(cellZ);

    float xs = x - cellX;
    float ys = y - cellY;
    float zs = z - cellZ;

    x1 *= FNL_PRIME_X;
    y1 *= FNL_PRIME_Y;
    z1 *= FNL_PRIME_Z;

    int x0 = x1 - FNL_PRIME_X;
    int y0 = y1 - FNL_PRIME_Y;
    int z0 = z1 - FNL_PRIME_Z;
    int x2 = x1 + FNL_PRIME_X;
    int y2 = y1 + FNL_PRIME_Y;
    int z2 = z1 + FNL_PRIME_Z;
    int x3 = x1 + (FNL_PRIME_X << 1);
    int y3 = y1 + (FNL_PRIME_Y << 1);
    int z3 = z1 + (FNL_PRIME_Z << 1);

    return fnlCubicLerp(
            fnlValueCubicPlane3(seed, x0, x1, x2, x3, y0, y1, y2, y3, z0, xs, ys),
            fnlValueCubicPlane3(seed, x0, x1, x2, x3, y0, y1, y2, y3, z1, xs, ys),
            fnlValueCubicPlane3(seed, x0, x1, x2, x3, y0, y1, y2, y3, z2, xs, ys),
            fnlValueCubicPlane3(seed, x0, x1, x2, x3, y0, y1, y2, y3, z3, xs, ys),
            zs) * FNL_SCALE_VALUE_CUBIC_3D;
}

// ---- Cellular (CellularNoiseGen) ----

float fnlCellularDistance2(int distanceFunction, float vecX, float vecY)
{
    if (distanceFunction == FNL_CELLULAR_DISTANCE_MANHATTAN)
    {
        return fnlFastAbs(vecX) + fnlFastAbs(vecY);
    }
    if (distanceFunction == FNL_CELLULAR_DISTANCE_HYBRID)
    {
        return (fnlFastAbs(vecX) + fnlFastAbs(vecY)) + (vecX * vecX + vecY * vecY);
    }
    return vecX * vecX + vecY * vecY;
}

float fnlCellularDistance3(int distanceFunction, float vecX, float vecY, float vecZ)
{
    if (distanceFunction == FNL_CELLULAR_DISTANCE_MANHATTAN)
    {
        return fnlFastAbs(vecX) + fnlFastAbs(vecY) + fnlFastAbs(vecZ);
    }
    if (distanceFunction == FNL_CELLULAR_DISTANCE_HYBRID)
    {
        return (fnlFastAbs(vecX) + fnlFastAbs(vecY) + fnlFastAbs(vecZ)) + (vecX * vecX + vecY * vecY + vecZ * vecZ);
    }
    return vecX * vecX + vecY * vecY + vecZ * vecZ;
}

float fnlCellularResult(int distanceFunction, int returnType, float distance0, float distance1, int closestHash)
{
    if (distanceFunction == FNL_CELLULAR_DISTANCE_EUCLIDEAN && returnType != FNL_CELLULAR_RETURN_CELL_VALUE)
    {
        distance0 = sqrt(distance0);
        if (returnType != FNL_CELLULAR_RETURN_DISTANCE)
        {
            distance1 = sqrt(distance1);
        }
    }

    switch (returnType)
    {
    case FNL_CELLULAR_RETURN_CELL_VALUE:
        return float(closestHash) * FNL_INV_2_31;
    case FNL_CELLULAR_RETURN_DISTANCE:
        return distance0 - 1;
    case FNL_CELLULAR_RETURN_DISTANCE2:
        return distance1 - 1;
    case FNL_CELLULAR_RETURN_DISTANCE2_ADD:
        return (distance1 + distance0) * 0.5f - 1;
    case FNL_CELLULAR_RETURN_DISTANCE2_SUB:
        return distance1 - distance0 - 1;
    case FNL_CELLULAR_RETURN_DISTANCE2_MUL:
        return distance1 * distance0 * 0.5f - 1;
    case FNL_CELLULAR_RETURN_DISTANCE2_DIV:
        return distance0 / distance1 - 1;
    default:
        return 0;
    }
}

float fnlSingleCellular2D(int seed, float x, float y, int distanceFunction, int returnType, float jitterModifier)
{
    int xr = fnlRoundLattice(x);
    int yr = fnlRoundLattice(y);
    float offsetX = float(xr) - x;
    float offsetY = float(yr) - y;

    float distance0 = FNL_FLOAT_MAX;
    float distance1 = FNL_FLOAT_MAX;
    int closestHash = 0;

    float cellularJitter = FNL_CELLULAR_JITTER_2D * jitterModifier;

    int xPrimed = (xr - 1) * FNL_PRIME_X;
    int yPrimedBase = (yr - 1) * FNL_PRIME_Y;

    [ForceUnroll]
    for (int dx = -1; dx <= 1; dx++)
    {
        int yPrimed = yPrimedBase;

        [ForceUnroll]
        for (int dy = -1; dy <= 1; dy++)
        {
            int hash = fnlHash2(seed, xPrimed, yPrimed);
            int idx = hash & (255 << 1);

            float vecX = (float(dx) + offsetX) + FNL_RAND_VECS_2D[idx] * cellularJitter;
            float vecY = (float(dy) + offsetY) + FNL_RAND_VECS_2D[idx | 1] * cellularJitter;

            float newDistance = fnlCellularDistance2(distanceFunction, vecX, vecY);

            distance1 = fnlFastMax(fnlFastMin(distance1, newDistance), distance0);
            if (newDistance < distance0)
            {
                distance0 = newDistance;
                closestHash = hash;
            }
            yPrimed += FNL_PRIME_Y;
        }
        xPrimed += FNL_PRIME_X;
    }

    return fnlCellularResult(distanceFunction, returnType, distance0, distance1, closestHash);
}

float fnlSingleCellular3D(int seed, float x, float y, float z, int distanceFunction, int returnType,
        float jitterModifier)
{
    int xr = fnlRoundLattice(x);
    int yr = fnlRoundLattice(y);
    int zr = fnlRoundLattice(z);
    float offsetX = float(xr) - x;
    float offsetY = float(yr) - y;
    float offsetZ = float(zr) - z;

    float distance0 = FNL_FLOAT_MAX;
    float distance1 = FNL_FLOAT_MAX;
    int closestHash = 0;

    float cellularJitter = FNL_CELLULAR_JITTER_3D * jitterModifier;

    int xPrimed = (xr - 1) * FNL_PRIME_X;
    int yPrimedBase = (yr - 1) * FNL_PRIME_Y;
    int zPrimedBase = (zr - 1) * FNL_PRIME_Z;

    [ForceUnroll]
    for (int dx = -1; dx <= 1; dx++)
    {
        int yPrimed = yPrimedBase;

        [ForceUnroll]
        for (int dy = -1; dy <= 1; dy++)
        {
            int zPrimed = zPrimedBase;

            [ForceUnroll]
            for (int dz = -1; dz <= 1; dz++)
            {
                int hash = fnlHash3(seed, xPrimed, yPrimed, zPrimed);
                int idx = hash & (255 << 2);

                float vecX = (float(dx) + offsetX) + FNL_RAND_VECS_3D[idx] * cellularJitter;
                float vecY = (float(dy) + offsetY) + FNL_RAND_VECS_3D[idx | 1] * cellularJitter;
                float vecZ = (float(dz) + offsetZ) + FNL_RAND_VECS_3D[idx | 2] * cellularJitter;

                float newDistance = fnlCellularDistance3(distanceFunction, vecX, vecY, vecZ);

                distance1 = fnlFastMax(fnlFastMin(distance1, newDistance), distance0);
                if (newDistance < distance0)
                {
                    distance0 = newDistance;
                    closestHash = hash;
                }
                zPrimed += FNL_PRIME_Z;
            }
            yPrimed += FNL_PRIME_Y;
        }
        xPrimed += FNL_PRIME_X;
    }

    return fnlCellularResult(distanceFunction, returnType, distance0, distance1, closestHash);
}

// ---- Generator dispatch (the facade's selected NoiseGenerator), on lattice-space coordinates ----

float fnlGenSingle2D(FnlSettings s, int seed, float x, float y)
{
    switch (s.noiseType)
    {
    case FNL_NOISE_OPENSIMPLEX2:
        return fnlSingleSimplex2D(seed, x, y);
    case FNL_NOISE_OPENSIMPLEX2S:
        return fnlSingleOpenSimplex2S2D(seed, x, y);
    case FNL_NOISE_CELLULAR:
        return fnlSingleCellular2D(seed, x, y, s.cellularDistanceFunction, s.cellularReturnType, s.cellularJitter);
    case FNL_NOISE_PERLIN:
        return fnlSinglePerlin2D(seed, x, y);
    case FNL_NOISE_VALUE_CUBIC:
        return fnlSingleValueCubic2D(seed, x, y);
    case FNL_NOISE_VALUE:
        return fnlSingleValue2D(seed, x, y);
    default:
        return 0;
    }
}

float fnlGenSingle3D(FnlSettings s, int seed, float x, float y, float z)
{
    switch (s.noiseType)
    {
    case FNL_NOISE_OPENSIMPLEX2:
        return fnlSingleOpenSimplex2_3D(seed, x, y, z);
    case FNL_NOISE_OPENSIMPLEX2S:
        return fnlSingleOpenSimplex2S3D(seed, x, y, z);
    case FNL_NOISE_CELLULAR:
        return fnlSingleCellular3D(seed, x, y, z, s.cellularDistanceFunction, s.cellularReturnType,
                s.cellularJitter);
    case FNL_NOISE_PERLIN:
        return fnlSinglePerlin3D(seed, x, y, z);
    case FNL_NOISE_VALUE_CUBIC:
        return fnlSingleValueCubic3D(seed, x, y, z);
    case FNL_NOISE_VALUE:
        return fnlSingleValue3D(seed, x, y, z);
    default:
        return 0;
    }
}

// ---- Fractals (FractalProcessor) ----

// NoiseConfig.calculateFractalBounding
float fnlFractalBounding(FnlSettings s, int octaves)
{
    float g = fnlFastAbs(s.gain);
    float amp = g;
    float ampFractal = 1.0f;
    for (int i = 1; i < octaves; i++)
    {
        ampFractal += amp;
        amp *= g;
    }
    return 1 / ampFractal;
}

bool fnlIsNoiseFractal(int fractalType)
{
    return fractalType == FNL_FRACTAL_FBM || fractalType == FNL_FRACTAL_RIDGED || fractalType == FNL_FRACTAL_PINGPONG
            || fractalType == FNL_FRACTAL_BILLOW || fractalType == FNL_FRACTAL_HYBRID_MULTI;
}

// The weight and remapped value of one FBm, Ridged, PingPong or Billow octave (FractalProcessor.accumulate).
float2 fnlFractalOctave(FnlSettings s, int type, bool clampFbm, float value)
{
    float weight;
    if (type == FNL_FRACTAL_FBM)
    {
        float v = value + 1;
        weight = (clampFbm ? fnlFastMin(v, 2.0f) : v) * 0.5f;
    }
    else if (type == FNL_FRACTAL_RIDGED)
    {
        weight = 1 - abs(value);
        value = 1 - 2 * abs(value);
    }
    else if (type == FNL_FRACTAL_PINGPONG)
    {
        weight = fnlPingPong((value + 1) * s.pingPongStrength);
        value = (weight - 0.5f) * 2;
    }
    else
    {
        weight = abs(value);
        value = weight * 2 - 1;
    }
    return float2(weight, value);
}

float fnlFractal2D(FnlSettings s, int type, int seed, int octaves, float x, float y)
{
    if (type == FNL_FRACTAL_HYBRID_MULTI)
    {
        float sum = fnlGenSingle2D(s, seed, x, y) + 1;
        seed++;
        float weight = sum;
        float amplitude = s.gain;
        float scale = s.lacunarity;
        for (int i = 1; i < octaves; i++)
        {
            weight = min(weight, 1.0f);
            float signal = (fnlGenSingle2D(s, seed, x * scale, y * scale) + 1) * amplitude;
            seed++;
            sum += weight * signal;
            weight *= signal;
            amplitude *= s.gain;
            scale *= s.lacunarity;
        }
        return sum * fnlFractalBounding(s, octaves) - 1;
    }

    float sum = 0;
    float amplitude = fnlFractalBounding(s, octaves);
    float scale = 1;
    for (int i = 0; i < octaves; i++)
    {
        float2 wv = fnlFractalOctave(s, type, true, fnlGenSingle2D(s, seed, x * scale, y * scale));
        seed++;
        sum += wv.y * amplitude;
        amplitude *= fnlLerp(1, wv.x, s.weightedStrength);
        amplitude *= s.gain;
        scale *= s.lacunarity;
    }
    return sum;
}

float fnlFractal3D(FnlSettings s, int type, int seed, int octaves, float x, float y, float z)
{
    if (type == FNL_FRACTAL_HYBRID_MULTI)
    {
        float sum = fnlGenSingle3D(s, seed, x, y, z) + 1;
        seed++;
        float weight = sum;
        float amplitude = s.gain;
        float scale = s.lacunarity;
        for (int i = 1; i < octaves; i++)
        {
            weight = min(weight, 1.0f);
            float signal = (fnlGenSingle3D(s, seed, x * scale, y * scale, z * scale) + 1) * amplitude;
            seed++;
            sum += weight * signal;
            weight *= signal;
            amplitude *= s.gain;
            scale *= s.lacunarity;
        }
        return sum * fnlFractalBounding(s, octaves) - 1;
    }

    float sum = 0;
    float amplitude = fnlFractalBounding(s, octaves);
    float scale = 1;
    for (int i = 0; i < octaves; i++)
    {
        float2 wv = fnlFractalOctave(s, type, false, fnlGenSingle3D(s, seed, x * scale, y * scale, z * scale));
        seed++;
        sum += wv.y * amplitude;
        amplitude *= fnlLerp(1, wv.x, s.weightedStrength);
        amplitude *= s.gain;
        scale *= s.lacunarity;
    }
    return sum;
}

// ---- 3D rotations (FastNoiseLite.sample3D, NoiseConfig.updateTransformType3D / updateWarpTransformType3D) ----

int fnlTransformType3D(FnlSettings s)
{
    if (s.rotationType3D == FNL_ROTATION_IMPROVE_XY_PLANES)
    {
        return FNL_TRANSFORM_IMPROVE_XY_PLANES;
    }
    if (s.rotationType3D == FNL_ROTATION_IMPROVE_XZ_PLANES)
    {
        return FNL_TRANSFORM_IMPROVE_XZ_PLANES;
    }
    if (s.noiseType == FNL_NOISE_OPENSIMPLEX2 || s.noiseType == FNL_NOISE_OPENSIMPLEX2S)
    {
        return FNL_TRANSFORM_DEFAULT_OPENSIMPLEX2;
    }
    return FNL_TRANSFORM_NONE;
}

int fnlWarpTransformType3D(FnlSettings s)
{
    if (s.rotationType3D == FNL_ROTATION_IMPROVE_XY_PLANES)
    {
        return FNL_TRANSFORM_IMPROVE_XY_PLANES;
    }
    if (s.rotationType3D == FNL_ROTATION_IMPROVE_XZ_PLANES)
    {
        return FNL_TRANSFORM_IMPROVE_XZ_PLANES;
    }
    if (s.domainWarpType == FNL_DOMAIN_WARP_OPENSIMPLEX2 || s.domainWarpType == FNL_DOMAIN_WARP_OPENSIMPLEX2_REDUCED)
    {
        return FNL_TRANSFORM_DEFAULT_OPENSIMPLEX2;
    }
    return FNL_TRANSFORM_NONE;
}

float3 fnlTransform3D(int transformType, float x, float y, float z)
{
    if (transformType == FNL_TRANSFORM_IMPROVE_XY_PLANES)
    {
        float xy = x + y;
        float s2 = xy * FNL_ROT_S2;
        z *= FNL_ROT_R3;
        x += s2 - z;
        y = y + s2 - z;
        z += xy * FNL_ROT_R3;
    }
    else if (transformType == FNL_TRANSFORM_IMPROVE_XZ_PLANES)
    {
        float xz = x + z;
        float s2 = xz * FNL_ROT_S2;
        y *= FNL_ROT_R3;
        x += s2 - y;
        z += s2 - y;
        y += xz * FNL_ROT_R3;
    }
    else if (transformType == FNL_TRANSFORM_DEFAULT_OPENSIMPLEX2)
    {
        float r = (x + y + z) * FNL_TWO_THIRDS;
        x = r - x;
        y = r - y;
        z = r - z;
    }
    return float3(x, y, z);
}

// ---- Public noise entry points (FastNoiseLite.sample2D / sample3D) ----

// FastNoiseLite.getNoiseWithSeed(seed, x, y): 2D noise at world coordinates with an explicit seed.
float fnlGetNoiseWithSeed2D(FnlSettings s, int seed, float x, float y)
{
    x *= s.frequency;
    y *= s.frequency;

    if (s.noiseType == FNL_NOISE_OPENSIMPLEX2 || s.noiseType == FNL_NOISE_OPENSIMPLEX2S)
    {
        float t = (x + y) * FNL_F2_NOISE;
        x += t;
        y += t;
    }

    if (fnlIsNoiseFractal(s.fractalType))
    {
        return fnlFractal2D(s, s.fractalType, seed, s.octaves, x, y);
    }
    return fnlGenSingle2D(s, seed, x, y);
}

// FastNoiseLite.getNoiseWithSeed(seed, x, y, z): 3D noise at world coordinates with an explicit seed.
float fnlGetNoiseWithSeed3D(FnlSettings s, int seed, float x, float y, float z)
{
    x *= s.frequency;
    y *= s.frequency;
    z *= s.frequency;

    float3 p = fnlTransform3D(fnlTransformType3D(s), x, y, z);

    if (fnlIsNoiseFractal(s.fractalType))
    {
        return fnlFractal3D(s, s.fractalType, seed, s.octaves, p.x, p.y, p.z);
    }
    return fnlGenSingle3D(s, seed, p.x, p.y, p.z);
}

// FastNoiseLite.GetNoise(x, y): 2D noise at world coordinates, bounded to about [-1, 1].
float fnlGetNoise2D(FnlSettings s, float x, float y)
{
    return fnlGetNoiseWithSeed2D(s, s.seed, x, y);
}

// FastNoiseLite.GetNoise(x, y, z): 3D noise at world coordinates, bounded to about [-1, 1].
float fnlGetNoise3D(FnlSettings s, float x, float y, float z)
{
    return fnlGetNoiseWithSeed3D(s, s.seed, x, y, z);
}

// ---- Domain warp (DomainWarpProcessor) ----

// The displacement of the OpenSimplex2 / OpenSimplex2Reduced gradient warp at one lattice-space vertex.
float2 fnlWarpVertex2D(int seed, int i, int j, float x, float y, bool outGradOnly)
{
    if (outGradOnly)
    {
        int hash = fnlHash2(seed, i, j) & (255 << 1);
        return float2(FNL_RAND_VECS_2D[hash], FNL_RAND_VECS_2D[hash | 1]);
    }
    int hash = fnlHash2(seed, i, j);
    int index1 = hash & (127 << 1);
    int index2 = (hash >> 7) & (255 << 1);
    float xg = FNL_GRADIENTS_2D[index1];
    float yg = FNL_GRADIENTS_2D[index1 | 1];
    float value = x * xg + y * yg;
    float xgo = FNL_RAND_VECS_2D[index2];
    float ygo = FNL_RAND_VECS_2D[index2 | 1];
    return float2(value * xgo, value * ygo);
}

float3 fnlWarpVertex3D(int seed, int i, int j, int k, float x, float y, float z, bool outGradOnly)
{
    if (outGradOnly)
    {
        int hash = fnlHash3(seed, i, j, k) & (255 << 2);
        return float3(FNL_RAND_VECS_3D[hash], FNL_RAND_VECS_3D[hash | 1], FNL_RAND_VECS_3D[hash | 2]);
    }
    int hash = fnlHash3(seed, i, j, k);
    int index1 = hash & (63 << 2);
    int index2 = (hash >> 6) & (255 << 2);
    float xg = FNL_GRADIENTS_3D[index1];
    float yg = FNL_GRADIENTS_3D[index1 | 1];
    float zg = FNL_GRADIENTS_3D[index1 | 2];
    float value = x * xg + y * yg + z * zg;
    float xgo = FNL_RAND_VECS_3D[index2];
    float ygo = FNL_RAND_VECS_3D[index2 | 1];
    float zgo = FNL_RAND_VECS_3D[index2 | 2];
    return float3(value * xgo, value * ygo, value * zgo);
}

float2 fnlSingleDomainWarpBasicGrid2D(int seed, float warpAmp, float frequency, float x, float y)
{
    float xf = x * frequency;
    float yf = y * frequency;

    float cellX = floor(xf);
    int x0 = int(cellX);
    float cellY = floor(yf);
    int y0 = int(cellY);

    float xs = fnlInterpHermite(xf - cellX);
    float ys = fnlInterpHermite(yf - cellY);

    x0 *= FNL_PRIME_X;
    y0 *= FNL_PRIME_Y;
    int x1 = x0 + FNL_PRIME_X;
    int y1 = y0 + FNL_PRIME_Y;

    int hash0 = fnlHash2(seed, x0, y0) & (255 << 1);
    int hash1 = fnlHash2(seed, x1, y0) & (255 << 1);

    float lx0x = fnlLerp(FNL_RAND_VECS_2D[hash0], FNL_RAND_VECS_2D[hash1], xs);
    float ly0x = fnlLerp(FNL_RAND_VECS_2D[hash0 | 1], FNL_RAND_VECS_2D[hash1 | 1], xs);

    hash0 = fnlHash2(seed, x0, y1) & (255 << 1);
    hash1 = fnlHash2(seed, x1, y1) & (255 << 1);

    float lx1x = fnlLerp(FNL_RAND_VECS_2D[hash0], FNL_RAND_VECS_2D[hash1], xs);
    float ly1x = fnlLerp(FNL_RAND_VECS_2D[hash0 | 1], FNL_RAND_VECS_2D[hash1 | 1], xs);

    return float2(fnlLerp(lx0x, lx1x, ys) * warpAmp, fnlLerp(ly0x, ly1x, ys) * warpAmp);
}

float3 fnlSingleDomainWarpBasicGrid3D(int seed, float warpAmp, float frequency, float x, float y, float z)
{
    float xf = x * frequency;
    float yf = y * frequency;
    float zf = z * frequency;

    float cellX = floor(xf);
    int x0 = int(cellX);
    float cellY = floor(yf);
    int y0 = int(cellY);
    float cellZ = floor(zf);
    int z0 = int(cellZ);

    float xs = fnlInterpHermite(xf - cellX);
    float ys = fnlInterpHermite(yf - cellY);
    float zs = fnlInterpHermite(zf - cellZ);

    x0 *= FNL_PRIME_X;
    y0 *= FNL_PRIME_Y;
    z0 *= FNL_PRIME_Z;
    int x1 = x0 + FNL_PRIME_X;
    int y1 = y0 + FNL_PRIME_Y;
    int z1 = z0 + FNL_PRIME_Z;

    int hash0 = fnlHash3(seed, x0, y0, z0) & (255 << 2);
    int hash1 = fnlHash3(seed, x1, y0, z0) & (255 << 2);

    float lx0x = fnlLerp(FNL_RAND_VECS_3D[hash0], FNL_RAND_VECS_3D[hash1], xs);
    float ly0x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 1], FNL_RAND_VECS_3D[hash1 | 1], xs);
    float lz0x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 2], FNL_RAND_VECS_3D[hash1 | 2], xs);

    hash0 = fnlHash3(seed, x0, y1, z0) & (255 << 2);
    hash1 = fnlHash3(seed, x1, y1, z0) & (255 << 2);

    float lx1x = fnlLerp(FNL_RAND_VECS_3D[hash0], FNL_RAND_VECS_3D[hash1], xs);
    float ly1x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 1], FNL_RAND_VECS_3D[hash1 | 1], xs);
    float lz1x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 2], FNL_RAND_VECS_3D[hash1 | 2], xs);

    float lx0y = fnlLerp(lx0x, lx1x, ys);
    float ly0y = fnlLerp(ly0x, ly1x, ys);
    float lz0y = fnlLerp(lz0x, lz1x, ys);

    hash0 = fnlHash3(seed, x0, y0, z1) & (255 << 2);
    hash1 = fnlHash3(seed, x1, y0, z1) & (255 << 2);

    lx0x = fnlLerp(FNL_RAND_VECS_3D[hash0], FNL_RAND_VECS_3D[hash1], xs);
    ly0x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 1], FNL_RAND_VECS_3D[hash1 | 1], xs);
    lz0x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 2], FNL_RAND_VECS_3D[hash1 | 2], xs);

    hash0 = fnlHash3(seed, x0, y1, z1) & (255 << 2);
    hash1 = fnlHash3(seed, x1, y1, z1) & (255 << 2);

    lx1x = fnlLerp(FNL_RAND_VECS_3D[hash0], FNL_RAND_VECS_3D[hash1], xs);
    ly1x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 1], FNL_RAND_VECS_3D[hash1 | 1], xs);
    lz1x = fnlLerp(FNL_RAND_VECS_3D[hash0 | 2], FNL_RAND_VECS_3D[hash1 | 2], xs);

    return float3(fnlLerp(lx0y, fnlLerp(lx0x, lx1x, ys), zs) * warpAmp,
            fnlLerp(ly0y, fnlLerp(ly0x, ly1x, ys), zs) * warpAmp,
            fnlLerp(lz0y, fnlLerp(lz0x, lz1x, ys), zs) * warpAmp);
}

float2 fnlSingleDomainWarpSimplexGradient(int seed, float warpAmp, float frequency, float x, float y,
        bool outGradOnly)
{
    x *= frequency;
    y *= frequency;

    float cellI = floor(x);
    int i = int(cellI);
    float cellJ = floor(y);
    int j = int(cellJ);
    float xi = x - cellI;
    float yi = y - cellJ;

    float t = (xi + yi) * FNL_G2;
    float x0 = xi - t;
    float y0 = yi - t;

    i *= FNL_PRIME_X;
    j *= FNL_PRIME_Y;

    float vx = 0;
    float vy = 0;

    float a = 0.5f - x0 * x0 - y0 * y0;
    if (a > 0)
    {
        float aaaa = (a * a) * (a * a);
        float2 o = fnlWarpVertex2D(seed, i, j, x0, y0, outGradOnly);
        vx += aaaa * o.x;
        vy += aaaa * o.y;
    }

    float c = FNL_SIMPLEX_C_T * t + (FNL_SIMPLEX_C_K + a);
    if (c > 0)
    {
        float x2 = x0 + FNL_2G2_MINUS_1;
        float y2 = y0 + FNL_2G2_MINUS_1;
        float cccc = (c * c) * (c * c);
        float2 o = fnlWarpVertex2D(seed, i + FNL_PRIME_X, j + FNL_PRIME_Y, x2, y2, outGradOnly);
        vx += cccc * o.x;
        vy += cccc * o.y;
    }

    if (y0 > x0)
    {
        float x1 = x0 + FNL_G2;
        float y1 = y0 + FNL_G2_MINUS_1;
        float b = 0.5f - x1 * x1 - y1 * y1;
        if (b > 0)
        {
            float bbbb = (b * b) * (b * b);
            float2 o = fnlWarpVertex2D(seed, i, j + FNL_PRIME_Y, x1, y1, outGradOnly);
            vx += bbbb * o.x;
            vy += bbbb * o.y;
        }
    }
    else
    {
        float x1 = x0 + FNL_G2_MINUS_1;
        float y1 = y0 + FNL_G2;
        float b = 0.5f - x1 * x1 - y1 * y1;
        if (b > 0)
        {
            float bbbb = (b * b) * (b * b);
            float2 o = fnlWarpVertex2D(seed, i + FNL_PRIME_X, j, x1, y1, outGradOnly);
            vx += bbbb * o.x;
            vy += bbbb * o.y;
        }
    }

    return float2(vx * warpAmp, vy * warpAmp);
}

float3 fnlSingleDomainWarpOpenSimplex2Gradient(int seed, float warpAmp, float frequency, float x, float y, float z,
        bool outGradOnly)
{
    x *= frequency;
    y *= frequency;
    z *= frequency;

    int i = fnlRoundLattice(x);
    int j = fnlRoundLattice(y);
    int k = fnlRoundLattice(z);
    float x0 = x - float(i);
    float y0 = y - float(j);
    float z0 = z - float(k);

    int xNSign = int(-x0 - 1.0f) | 1;
    int yNSign = int(-y0 - 1.0f) | 1;
    int zNSign = int(-z0 - 1.0f) | 1;

    float ax0 = float(xNSign) * -x0;
    float ay0 = float(yNSign) * -y0;
    float az0 = float(zNSign) * -z0;

    i *= FNL_PRIME_X;
    j *= FNL_PRIME_Y;
    k *= FNL_PRIME_Z;

    float vx = 0;
    float vy = 0;
    float vz = 0;

    float a = (0.6f - x0 * x0) - (y0 * y0 + z0 * z0);
    [ForceUnroll]
    for (int l = 0; l < 2; l++)
    {
        if (a > 0)
        {
            float aaaa = (a * a) * (a * a);
            float3 o = fnlWarpVertex3D(seed, i, j, k, x0, y0, z0, outGradOnly);
            vx += aaaa * o.x;
            vy += aaaa * o.y;
            vz += aaaa * o.z;
        }

        float b = a;
        int i1 = i;
        int j1 = j;
        int k1 = k;
        float x1 = x0;
        float y1 = y0;
        float z1 = z0;

        if (ax0 >= ay0 && ax0 >= az0)
        {
            x1 += float(xNSign);
            b = b + ax0 + ax0;
            i1 -= xNSign * FNL_PRIME_X;
        }
        else if (ay0 > ax0 && ay0 >= az0)
        {
            y1 += float(yNSign);
            b = b + ay0 + ay0;
            j1 -= yNSign * FNL_PRIME_Y;
        }
        else
        {
            z1 += float(zNSign);
            b = b + az0 + az0;
            k1 -= zNSign * FNL_PRIME_Z;
        }

        if (b > 1)
        {
            b -= 1;
            float bbbb = (b * b) * (b * b);
            float3 o = fnlWarpVertex3D(seed, i1, j1, k1, x1, y1, z1, outGradOnly);
            vx += bbbb * o.x;
            vy += bbbb * o.y;
            vz += bbbb * o.z;
        }

        // Java breaks here on the second pass; a guard keeps the unrolled loop free of break.
        if (l == 0)
        {
            ax0 = 0.5f - ax0;
            ay0 = 0.5f - ay0;
            az0 = 0.5f - az0;

            x0 = float(xNSign) * ax0;
            y0 = float(yNSign) * ay0;
            z0 = float(zNSign) * az0;

            a += (0.75f - ax0) - (ay0 + az0);

            i += (xNSign >> 1) & FNL_PRIME_X;
            j += (yNSign >> 1) & FNL_PRIME_Y;
            k += (zNSign >> 1) & FNL_PRIME_Z;

            xNSign = -xNSign;
            yNSign = -yNSign;
            zNSign = -zNSign;

            seed += 1293373;
        }
    }

    return float3(vx * warpAmp, vy * warpAmp, vz * warpAmp);
}

// DomainWarpProcessor.doSingleDomainWarp: the displacement of one warp octave at transformed coordinates.
float2 fnlDoSingleDomainWarp2D(FnlSettings s, int seed, float amp, float freq, float x, float y)
{
    switch (s.domainWarpType)
    {
    case FNL_DOMAIN_WARP_OPENSIMPLEX2:
        return fnlSingleDomainWarpSimplexGradient(seed, amp * FNL_WARP_AMP_OPENSIMPLEX2_2D, freq, x, y, false);
    case FNL_DOMAIN_WARP_OPENSIMPLEX2_REDUCED:
        return fnlSingleDomainWarpSimplexGradient(seed, amp * 16.0f, freq, x, y, true);
    case FNL_DOMAIN_WARP_BASIC_GRID:
        return fnlSingleDomainWarpBasicGrid2D(seed, amp, freq, x, y);
    default:
        return float2(0, 0);
    }
}

float3 fnlDoSingleDomainWarp3D(FnlSettings s, int seed, float amp, float freq, float x, float y, float z)
{
    switch (s.domainWarpType)
    {
    case FNL_DOMAIN_WARP_OPENSIMPLEX2:
        return fnlSingleDomainWarpOpenSimplex2Gradient(seed, amp * FNL_WARP_AMP_OPENSIMPLEX2_3D, freq, x, y, z, false);
    case FNL_DOMAIN_WARP_OPENSIMPLEX2_REDUCED:
        return fnlSingleDomainWarpOpenSimplex2Gradient(seed, amp * FNL_WARP_AMP_REDUCED_3D, freq, x, y, z, true);
    case FNL_DOMAIN_WARP_BASIC_GRID:
        return fnlSingleDomainWarpBasicGrid3D(seed, amp, freq, x, y, z);
    default:
        return float3(0, 0, 0);
    }
}

// The domain warp 2D skew, applied for the OpenSimplex2 warp types.
float2 fnlWarpSkew2D(FnlSettings s, float2 p)
{
    if (s.domainWarpType == FNL_DOMAIN_WARP_OPENSIMPLEX2 || s.domainWarpType == FNL_DOMAIN_WARP_OPENSIMPLEX2_REDUCED)
    {
        float t = (p.x + p.y) * FNL_F2_WARP;
        p.x += t;
        p.y += t;
    }
    return p;
}

// FastNoiseLite.DomainWarp(Vector2): the warped position of p. The fractal type selects single (any type but the
// two DomainWarp ones), progressive or independent warping.
float2 fnlDomainWarp2D(FnlSettings s, float2 p)
{
    int seed = s.seed;
    float amp = s.domainWarpAmp * fnlFractalBounding(s, s.octaves);
    float freq = s.frequency;

    if (s.fractalType == FNL_FRACTAL_DOMAIN_WARP_PROGRESSIVE)
    {
        for (int i = 0; i < s.octaves; i++)
        {
            float2 q = fnlWarpSkew2D(s, p);
            p += fnlDoSingleDomainWarp2D(s, seed, amp, freq, q.x, q.y);
            seed++;
            amp *= s.gain;
            freq *= s.lacunarity;
        }
    }
    else if (s.fractalType == FNL_FRACTAL_DOMAIN_WARP_INDEPENDENT)
    {
        float2 q = fnlWarpSkew2D(s, p);
        for (int i = 0; i < s.octaves; i++)
        {
            p += fnlDoSingleDomainWarp2D(s, seed, amp, freq, q.x, q.y);
            seed++;
            amp *= s.gain;
            freq *= s.lacunarity;
        }
    }
    else
    {
        float2 q = fnlWarpSkew2D(s, p);
        p += fnlDoSingleDomainWarp2D(s, seed, amp, freq, q.x, q.y);
    }
    return p;
}

// FastNoiseLite.DomainWarp(Vector3): the warped position of p (see fnlDomainWarp2D).
float3 fnlDomainWarp3D(FnlSettings s, float3 p)
{
    int seed = s.seed;
    float amp = s.domainWarpAmp * fnlFractalBounding(s, s.octaves);
    float freq = s.frequency;
    int transformType = fnlWarpTransformType3D(s);

    if (s.fractalType == FNL_FRACTAL_DOMAIN_WARP_PROGRESSIVE)
    {
        for (int i = 0; i < s.octaves; i++)
        {
            float3 q = fnlTransform3D(transformType, p.x, p.y, p.z);
            p += fnlDoSingleDomainWarp3D(s, seed, amp, freq, q.x, q.y, q.z);
            seed++;
            amp *= s.gain;
            freq *= s.lacunarity;
        }
    }
    else if (s.fractalType == FNL_FRACTAL_DOMAIN_WARP_INDEPENDENT)
    {
        float3 q = fnlTransform3D(transformType, p.x, p.y, p.z);
        for (int i = 0; i < s.octaves; i++)
        {
            p += fnlDoSingleDomainWarp3D(s, seed, amp, freq, q.x, q.y, q.z);
            seed++;
            amp *= s.gain;
            freq *= s.lacunarity;
        }
    }
    else
    {
        float3 q = fnlTransform3D(transformType, p.x, p.y, p.z);
        p += fnlDoSingleDomainWarp3D(s, seed, amp, freq, q.x, q.y, q.z);
    }
    return p;
}
