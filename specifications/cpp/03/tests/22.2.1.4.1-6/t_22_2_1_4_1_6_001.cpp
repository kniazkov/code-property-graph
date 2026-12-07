#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::codecvt<char, char, mbstate_t>& cv =
        std::use_facet<std::codecvt<char, char, mbstate_t> >(loc);
    mbstate_t st;
    const char src[] = "abc";
    assert(cv.length(st, src, src + 3, 10) == 3);
    return 0;
}
