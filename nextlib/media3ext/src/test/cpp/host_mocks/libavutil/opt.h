#ifndef MOCK_LIBAVUTIL_OPT_H
#define MOCK_LIBAVUTIL_OPT_H

#include "mock_common.h"

int av_opt_set(void *obj, const char *name, const char *val, int search_flags);
int av_opt_set_int(void *obj, const char *name, int64_t val, int search_flags);
int av_opt_get_int(void *obj, const char *name, int search_flags, int64_t *out_val);
int av_opt_get_sample_fmt(void *obj, const char *name, int search_flags, AVSampleFormat *out_fmt);
int av_opt_get_chlayout(void *obj, const char *name, int search_flags, AVChannelLayout *layout);

#endif
