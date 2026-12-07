#include <cassert>
#include <cwchar>
#include <string>

int main() {
    mbstate_t s;
    std::char_traits<char>::state_type t;
    (void)s;
    (void)t;
    assert(true);
    return 0;
}
