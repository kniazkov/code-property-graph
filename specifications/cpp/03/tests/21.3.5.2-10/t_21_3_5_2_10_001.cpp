#include <cassert>
#include <string>

int main() {
    char a[2];
    a[0] = 'c';
    a[1] = 'd';
    std::string s("ab");
    s.append(a, a + 2);
    assert(s == "abcd");
    return 0;
}
