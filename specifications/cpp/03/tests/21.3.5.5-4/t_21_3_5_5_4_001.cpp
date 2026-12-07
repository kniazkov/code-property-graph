#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    std::string& r = s.erase(1, 2);
    assert(&r == &s);
    assert(s == "adef");
    return 0;
}
