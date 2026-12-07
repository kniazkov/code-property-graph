#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    const char s[] = "a1b2";
    assert(f.scan_not(std::ctype_base::digit, s, s + 4) == s);
    return 0;
}
