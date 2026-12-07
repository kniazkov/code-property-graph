#include <cassert>
#include <string>

int main() {
    std::char_traits<wchar_t>::pos_type p = std::char_traits<wchar_t>::pos_type(0);
    (void)p;
    assert(true);
    return 0;
}
