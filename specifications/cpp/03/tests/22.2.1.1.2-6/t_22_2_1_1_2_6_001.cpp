#include <cassert>
#include <locale>

int main() {
    std::locale loc;
    const std::ctype<char>& f = std::use_facet<std::ctype<char> >(loc);
    const char s[] = "1234";
    assert(f.scan_not(std::ctype_base::digit, s, s + 4) == s + 4);
    return 0;
}
