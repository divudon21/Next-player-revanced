#ifndef MOCK_LIBSWSCALE_SWSCALE_H
#define MOCK_LIBSWSCALE_SWSCALE_H

#include "../libavutil/mock_common.h"

#define SWS_FAST_BILINEAR 1
#define SWS_BILINEAR 2
#define SWS_CS_ITU709 1
#define SWS_CS_ITU601 5
#define SWS_CS_BT2020 9

struct SwsFilter {};
struct SwsContext {
    int threads = 0;
};

SwsContext *sws_alloc_context();
int sws_init_context(SwsContext *c, SwsFilter *, SwsFilter *);
void sws_freeContext(SwsContext *c);
const int *sws_getCoefficients(int colorspace);
int sws_setColorspaceDetails(SwsContext *c, const int inv_table[4], int srcRange,
                             const int table[4], int dstRange, int brightness,
                             int contrast, int saturation);
SwsContext *sws_getCachedContext(SwsContext *context, int, int, AVPixelFormat,
                                 int, int, AVPixelFormat, int, SwsFilter *, SwsFilter *, const double *);
int sws_scale(SwsContext *c, const uint8_t *const srcSlice[], const int srcStride[],
              int srcSliceY, int srcSliceH, uint8_t *const dst[], const int dstStride[]);
int sws_scale_frame(SwsContext *c, AVFrame *dst, const AVFrame *src);

#endif
