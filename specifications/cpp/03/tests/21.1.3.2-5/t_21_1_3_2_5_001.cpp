#include <cassert>
#include <string>

int main() {
    wchar_t c = L'a';
    std::char_traits<wchar_t>::assign(c, L'b');
    assert(c == L'b');
    assert(std::char_traits<wchar_t>::eq(L'a', L'a'));
    assert(std::char_traits<wchar_t>::lt(L'a', L'b'));
    return 0;
}
