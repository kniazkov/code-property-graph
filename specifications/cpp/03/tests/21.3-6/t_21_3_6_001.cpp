#include <cassert>
#include <string>

int main() {
    std::string s1("abc");
    std::string s2 = s1;
    s1[0] = 'x';
    assert(s1 == "xbc");
    assert(s2 == "abc");
    return 0;
}
