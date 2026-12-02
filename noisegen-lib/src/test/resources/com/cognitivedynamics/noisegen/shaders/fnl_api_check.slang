// SPIR-V and Metal compile check for SlangParityTest: one compute entry point that reaches every public function of
// the module through `import`, the other way to use it besides #include.
import fastnoiselite;

[[vk::binding(0, 0)]] RWStructuredBuffer<float4> o;
[[vk::push_constant]] ConstantBuffer<FnlSettings> settings;

[shader("compute")]
[numthreads(64, 1, 1)]
void fnl_api_check(uint3 id : SV_DispatchThreadID)
{
    FnlSettings s = settings;
    FnlSettings d = fnlDefaultSettings();
    float x = float(id.x) * 1.5f;
    float y = float(id.y) * 2.5f;
    float z = float(id.z) * 3.5f;

    float2 w2 = fnlDomainWarp2D(s, float2(x, y));
    float3 w3 = fnlDomainWarp3D(s, float3(x, y, z));

    float4 r;
    r.x = fnlGetNoise2D(s, w2.x, w2.y) + fnlGetNoise2D(d, x, y);
    r.y = fnlGetNoise3D(s, w3.x, w3.y, w3.z);
    r.z = fnlGetNoiseWithSeed2D(s, s.seed + 1, x, y);
    r.w = fnlGetNoiseWithSeed3D(s, s.seed + 2, x, y, z);
    o[id.x] = r;
}
