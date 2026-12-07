#include <cassert>
#include <cstring>
#include <string>

int main() {
    const char* p = "abc";
    const char* q = "abd";
    assert(std::char_traits<char>::compare(p, q, 3) < 0);
    assert(std::char_traits<char>::length(p) == 3);
    assert(std::char_traits<char>::find(p, 3, 'b') == p + 1);
    char buf[4];
    std::char_traits<char>::copy(buf, p, 4);
    assert(std::char_traits<char>::compare(buf, p, 4) == 0);
    std::char_traits<char>::assign(buf, 3, 'z');
    assert(buf[0] == 'z');
    return 0;
}
