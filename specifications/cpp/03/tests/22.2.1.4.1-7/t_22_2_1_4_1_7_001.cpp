#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::codecvt<char, char, mbstate_t>& cv =
        std::use_facet<std::codecvt<char, char, mbstate_t> >(loc);
    assert(cv.max_length() == 1);
    return 0;
}
