#include <cassert>
#include <string>

int main() {
    const char* p = "XYZ";
    std::string s("abcdef");
    s.replace(s.begin() + 1, s.begin() + 3, p);
    assert(s.size() == 7);
    return 0;
}
