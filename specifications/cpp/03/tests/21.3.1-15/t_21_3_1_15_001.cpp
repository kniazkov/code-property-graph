#include <cassert>
#include <string>

int main() {
    char a[3];
    a[0] = 'a';
    a[1] = 'b';
    a[2] = 'c';
    std::string r(a, a + 3);
    assert(r == "abc");
    std::string i(3, 65);
    assert(i == "AAA");
    return 0;
}
