#include <cassert>
#include <string>

int main() {
    char a[2];
    a[0] = 'c';
    a[1] = 'd';
    std::string s("ab");
    s.assign(a, a + 2);
    assert(s == "cd");
    return 0;
}
