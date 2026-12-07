#include <cassert>
#include <string>

int main() {
    const char* p = "XY";
    std::string s("abcdef");
    s.replace(1, 2, p);
    assert(s == "aXYdef");
    return 0;
}
