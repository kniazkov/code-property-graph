#include <cassert>
#include <string>

int main() {
    std::char_traits<char>::off_type o = 0;
    std::char_traits<char>::pos_type p = std::char_traits<char>::pos_type(0);
    assert(o == 0);
    (void)p;
    return 0;
}
