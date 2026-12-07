#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::codecvt<char, char, mbstate_t>& cv =
        std::use_facet<std::codecvt<char, char, mbstate_t> >(loc);
    mbstate_t st;
    char dst[3];
    char* to_next = 0;
    std::codecvt_base::result r = cv.unshift(st, dst, dst + 3, to_next);
    assert(r == std::codecvt_base::noconv);
    return 0;
}
