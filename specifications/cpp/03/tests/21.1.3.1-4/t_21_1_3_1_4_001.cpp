#include <cassert>
#include <string>

int main() {
    std::char_traits<char>::off_type o = 0;
    assert(o == 0);
    return 0;
}
