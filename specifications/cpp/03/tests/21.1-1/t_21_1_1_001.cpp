#include <cassert>
#include <string>

int main() {
    assert(std::char_traits<char>::eq('a', 'a'));
    return 0;
}
