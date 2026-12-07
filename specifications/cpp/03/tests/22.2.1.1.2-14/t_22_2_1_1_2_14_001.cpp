#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    char src[2];
    src[0] = 'a';
    src[1] = 'b';
    char dst[2];
    assert(f.narrow(src, src + 2, '?', dst) == src + 2);
    return 0;
}
