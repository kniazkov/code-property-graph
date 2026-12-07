#include <cassert>
#include <string>

int main() {
    char a[2];
    a[0] = 'X';
    a[1] = 'Y';
    std::string s("abcdef");
    s.replace(s.begin() + 1, s.begin() + 3, a, a + 2);
    assert(s == "aXYdef");
    return 0;
}
