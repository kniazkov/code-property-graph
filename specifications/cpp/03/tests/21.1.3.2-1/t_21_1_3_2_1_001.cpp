#include <cassert>
#include <string>

int main() {
    std::char_traits<wchar_t>::int_type i = 0;
    std::char_traits<wchar_t>::pos_type p = std::char_traits<wchar_t>::pos_type(0);
    std::char_traits<wchar_t>::state_type s;
    assert(i == 0);
    (void)p;
    (void)s;
    return 0;
}
