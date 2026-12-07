#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    std::string::iterator r = s.erase(s.begin() + 1, s.begin() + 3);
    assert(s == "adef");
    assert(*r == 'd');
    return 0;
}
