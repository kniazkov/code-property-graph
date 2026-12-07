#include <cassert>
#include <string>

int main() {
    std::char_traits<char> t;
    assert(t.eq('a', 'a'));
    return 0;
}
