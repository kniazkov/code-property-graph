#include <cassert>
#include <string>

int main() {
    std::char_traits<char>::state_type s;
    std::char_traits<char>::state_type t(s);
    s = t;
    assert(true);
    return 0;
}
