#include <cassert>
#include <string>

int main() {
    std::char_traits<char>::int_type i = 0;
    std::char_traits<char>::off_type o = 0;
    std::char_traits<char>::pos_type p = std::char_traits<char>::pos_type(0);
    std::char_traits<char>::state_type s;
    assert(i == 0);
    (void)o;
    (void)p;
    (void)s;
    return 0;
}
