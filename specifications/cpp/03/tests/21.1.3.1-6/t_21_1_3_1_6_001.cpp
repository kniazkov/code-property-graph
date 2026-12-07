#include <cassert>
#include <string>

int main() {
    char c = 'a';
    std::char_traits<char>::assign(c, 'b');
    assert(c == 'b');
    assert(std::char_traits<char>::eq('a', 'a'));
    assert(std::char_traits<char>::lt('a', 'b'));
    return 0;
}
