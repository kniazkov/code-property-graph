#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.replace(s.begin() + 1, s.begin() + 3, std::string("XY"));
    assert(s.size() == 6);
    return 0;
}
