#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    const char s[] = "a1b2";
    std::ctype<char>::mask vec[4];
    assert(f.is(s, s + 4, vec) == s + 4);
    return 0;
}
