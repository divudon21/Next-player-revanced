#ifndef NEXTLIB_TEST_MOCK_HOOKS_H
#define NEXTLIB_TEST_MOCK_HOOKS_H

struct MockFfmpegCounters {
    int swr_free_calls = 0;
    int sws_set_colorspace_calls = 0;
};

MockFfmpegCounters &mockFfmpegCounters();

#endif // NEXTLIB_TEST_MOCK_HOOKS_H
