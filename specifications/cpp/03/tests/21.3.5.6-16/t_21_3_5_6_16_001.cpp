#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.replace(s.begin() + 1, s.begin() + 3, "XYZ", 3);
    assert(s.size() == 7);
    return 0;
}
