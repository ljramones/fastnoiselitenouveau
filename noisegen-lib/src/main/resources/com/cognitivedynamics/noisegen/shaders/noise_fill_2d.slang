// noise_fill_2d: fills a row-major grid with FastNoiseLite 2D noise. Element i (i < count) of `o` is
// fnlGetNoise2D(settings, originX + (i % width) * step, originY + (i / width) * step).
//
// ABI (DynamisGPU KernelLibrary): slot 0 is the FP32 output storage buffer; the 22-word parameter block comes last,
// as push constants on Vulkan and setBytes at index 1 on Metal, little-endian 32-bit fields in declaration order.
// The first 16 words are FnlSettings (NoiseShaders.settingsWords in Java). Local size 64,1,1; the kernel guards the
// final partial group, so dispatch ceil(count / 64) groups.
// Kernels-file line for ShaderBuild: noise_fill_2d noise_fill_2d.slang noise_fill_2d
#include "fastnoiselite.slang"

struct NoiseFill2DParams
{
    int seed;
    float frequency;
    int noiseType;
    int rotationType3D;
    int fractalType;
    int octaves;
    float lacunarity;
    float gain;
    float weightedStrength;
    float pingPongStrength;
    int cellularDistanceFunction;
    int cellularReturnType;
    float cellularJitter;
    int domainWarpType;
    float domainWarpAmp;
    int reserved;
    uint width;   // grid width in elements, at least 1
    uint count;   // elements to write
    float originX;
    float originY;
    float step;   // world-space distance between neighbouring elements
    uint pad;     // ignored
};

[[vk::binding(0, 0)]] RWStructuredBuffer<float> o;
[[vk::push_constant]] ConstantBuffer<NoiseFill2DParams> p;

[shader("compute")]
[numthreads(64, 1, 1)]
void noise_fill_2d(uint3 id : SV_DispatchThreadID)
{
    uint i = id.x;
    if (i < p.count)
    {
        FnlSettings s;
        s.seed = p.seed;
        s.frequency = p.frequency;
        s.noiseType = p.noiseType;
        s.rotationType3D = p.rotationType3D;
        s.fractalType = p.fractalType;
        s.octaves = p.octaves;
        s.lacunarity = p.lacunarity;
        s.gain = p.gain;
        s.weightedStrength = p.weightedStrength;
        s.pingPongStrength = p.pingPongStrength;
        s.cellularDistanceFunction = p.cellularDistanceFunction;
        s.cellularReturnType = p.cellularReturnType;
        s.cellularJitter = p.cellularJitter;
        s.domainWarpType = p.domainWarpType;
        s.domainWarpAmp = p.domainWarpAmp;
        s.reserved = 0;

        float x = p.originX + float(i % p.width) * p.step;
        float y = p.originY + float(i / p.width) * p.step;
        o[i] = fnlGetNoise2D(s, x, y);
    }
}
