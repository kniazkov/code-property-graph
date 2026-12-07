#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::codecvt<char, char, mbstate_t>& cv =
        std::use_facet<std::codecvt<char, char, mbstate_t> >(loc);
    mbstate_t st;
    const char src[] = "abc";
    const char* from_next = 0;
    char dst[3];
    char* to_next = 0;
    cv.in(st, src, src + 3, from_next, dst, dst + 3, to_next);
    assert(true);
    return 0;
}
