#include <cassert>
#include <string>

int main() {
    assert(std::char_traits<char>::compare("a", "b", 1) < 0);
    return 0;
}
