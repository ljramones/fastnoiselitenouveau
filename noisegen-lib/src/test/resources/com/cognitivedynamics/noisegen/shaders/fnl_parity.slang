// Parity harness for SlangParityTest: exposes the module to C++ (slangc -target cpp) as one C function.
#include "fastnoiselite.slang"

// The settings from the 16 words of NoiseShaders.settingsWords, in FnlSettings field order.
FnlSettings fnlParitySettings(int w0, int w1, int w2, int w3, int w4, int w5, int w6, int w7, int w8, int w9,
        int w10, int w11, int w12, int w13, int w14, int w15)
{
    FnlSettings s;
    s.seed = w0;
    s.frequency = asfloat(w1);
    s.noiseType = w2;
    s.rotationType3D = w3;
    s.fractalType = w4;
    s.octaves = w5;
    s.lacunarity = asfloat(w6);
    s.gain = asfloat(w7);
    s.weightedStrength = asfloat(w8);
    s.pingPongStrength = asfloat(w9);
    s.cellularDistanceFunction = w10;
    s.cellularReturnType = w11;
    s.cellularJitter = asfloat(w12);
    s.domainWarpType = w13;
    s.domainWarpAmp = asfloat(w14);
    s.reserved = w15;
    return s;
}

// Word i of fnlDefaultSettings(), as int bits.
int fnlParityDefaultWord(int i)
{
    FnlSettings d = fnlDefaultSettings();
    int words[16] = { d.seed, asint(d.frequency), d.noiseType, d.rotationType3D, d.fractalType, d.octaves,
            asint(d.lacunarity), asint(d.gain), asint(d.weightedStrength), asint(d.pingPongStrength),
            d.cellularDistanceFunction, d.cellularReturnType, asint(d.cellularJitter), d.domainWarpType,
            asint(d.domainWarpAmp), d.reserved };
    return words[i];
}

// Table entry `index` of table 0 (FNL_GRADIENTS_2D), 1 (FNL_RAND_VECS_2D), 2 (FNL_GRADIENTS_3D) or 3 (FNL_RAND_VECS_3D).
float fnlParityTable(int table, int index)
{
    switch (table)
    {
    case 0:
        return FNL_GRADIENTS_2D[index];
    case 1:
        return FNL_RAND_VECS_2D[index];
    case 2:
        return FNL_GRADIENTS_3D[index];
    default:
        return FNL_RAND_VECS_3D[index];
    }
}

// One evaluation, as the bits of its float result. Modes: 0 GetNoise 2D, 1 GetNoise 3D, 2-3 DomainWarp 2D x/y,
// 4-6 DomainWarp 3D x/y/z, 7 table entry (w0 = table, w1 = index), 8 default-settings word w0; and on lattice-space
// coordinates, without frequency or rotation: 9 / 10 the selected generator in 2D / 3D, 11 / 12 the selected
// fractal in 2D / 3D (seed and octaves from the settings).
export __extern_cpp int fnlParityEval(int mode, int w0, int w1, int w2, int w3, int w4, int w5, int w6, int w7,
        int w8, int w9, int w10, int w11, int w12, int w13, int w14, int w15, int xBits, int yBits, int zBits)
{
    FnlSettings s = fnlParitySettings(w0, w1, w2, w3, w4, w5, w6, w7, w8, w9, w10, w11, w12, w13, w14, w15);
    float x = asfloat(xBits);
    float y = asfloat(yBits);
    float z = asfloat(zBits);
    switch (mode)
    {
    case 0:
        return asint(fnlGetNoise2D(s, x, y));
    case 1:
        return asint(fnlGetNoise3D(s, x, y, z));
    case 2:
        return asint(fnlDomainWarp2D(s, float2(x, y)).x);
    case 3:
        return asint(fnlDomainWarp2D(s, float2(x, y)).y);
    case 4:
        return asint(fnlDomainWarp3D(s, float3(x, y, z)).x);
    case 5:
        return asint(fnlDomainWarp3D(s, float3(x, y, z)).y);
    case 6:
        return asint(fnlDomainWarp3D(s, float3(x, y, z)).z);
    case 7:
        return asint(fnlParityTable(w0, w1));
    case 9:
        return asint(fnlGenSingle2D(s, s.seed, x, y));
    case 10:
        return asint(fnlGenSingle3D(s, s.seed, x, y, z));
    case 11:
        return asint(fnlFractal2D(s, s.fractalType, s.seed, s.octaves, x, y));
    case 12:
        return asint(fnlFractal3D(s, s.fractalType, s.seed, s.octaves, x, y, z));
    default:
        return fnlParityDefaultWord(w0);
    }
}
