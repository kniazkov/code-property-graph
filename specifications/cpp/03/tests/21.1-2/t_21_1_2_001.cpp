#include <cassert>
#include <string>

int main() {
    std::basic_string<char> s("x");
    assert(s[0] == 'x');
    return 0;
}
