#include <cassert>
#include <string>

int main() {
    std::char_traits<char> t;
    assert(t.length("abc") == 3);
    return 0;
}
