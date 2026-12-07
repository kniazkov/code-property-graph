#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.replace(1, 2, std::string("XY"));
    assert(s == "aXYdef");
    return 0;
}
