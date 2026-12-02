// Driver for SlangParityTest. Reads one request per line from stdin: 20 hexadecimal 32-bit words (mode, the 16
// settings words, then the bits of x, y and z). Writes each result's 32 bits as 8 hexadecimal digits per line.
#include <cstdint>
#include <cstdio>

extern "C" int32_t fnlParityEval(int32_t mode, int32_t w0, int32_t w1, int32_t w2, int32_t w3, int32_t w4,
        int32_t w5, int32_t w6, int32_t w7, int32_t w8, int32_t w9, int32_t w10, int32_t w11, int32_t w12,
        int32_t w13, int32_t w14, int32_t w15, int32_t xBits, int32_t yBits, int32_t zBits);

int main()
{
    unsigned int v[20];
    for (;;)
    {
        int n = 0;
        for (; n < 20; n++)
        {
            if (std::scanf("%x", &v[n]) != 1) break;
        }
        if (n == 0) return 0;
        if (n != 20)
        {
            std::fprintf(stderr, "truncated request: %d words\n", n);
            return 2;
        }
        int32_t w[20];
        for (int i = 0; i < 20; i++) w[i] = (int32_t) v[i];
        int32_t r = fnlParityEval(w[0], w[1], w[2], w[3], w[4], w[5], w[6], w[7], w[8], w[9], w[10], w[11],
                w[12], w[13], w[14], w[15], w[16], w[17], w[18], w[19]);
        std::printf("%08x\n", (unsigned int) r);
    }
}
