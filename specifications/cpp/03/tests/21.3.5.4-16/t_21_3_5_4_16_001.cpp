#include <cassert>
#include <string>

int main() {
    char a[2];
    a[0] = 'X';
    a[1] = 'Y';
    std::string s("ab");
    std::string::iterator p = s.begin() + 1;
    s.insert(p, a, a + 2);
    assert(s == "aXYb");
    return 0;
}
