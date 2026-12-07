#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(s.at(1) == s[1]);
    return 0;
}
