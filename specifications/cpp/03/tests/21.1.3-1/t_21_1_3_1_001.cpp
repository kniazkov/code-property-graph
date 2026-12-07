#include <cassert>
#include <string>

int main() {
    assert(std::char_traits<char>::eq('a', 'a'));
    assert(std::char_traits<wchar_t>::eq(L'a', L'a'));
    return 0;
}
