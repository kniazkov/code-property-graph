#include <cassert>
#include <string>

int main() {
    std::char_traits<char>::pos_type p = std::char_traits<char>::pos_type(0);
    (void)p;
    assert(true);
    return 0;
}
