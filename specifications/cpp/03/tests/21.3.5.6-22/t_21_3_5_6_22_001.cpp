#include <cassert>
#include <string>

int main() {
    char a[3];
    a[0] = 'X';
    a[1] = 'Y';
    a[2] = 'Z';
    std::string s("abcdef");
    s.replace(s.begin() + 1, s.begin() + 3, a, a + 3);
    assert(s.size() == 7);
    return 0;
}
