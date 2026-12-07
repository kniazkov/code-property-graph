#include <cassert>
#include <string>

int main() {
    std::char_traits<char>::char_type c = 'a';
    assert(c == 'a');
    return 0;
}
