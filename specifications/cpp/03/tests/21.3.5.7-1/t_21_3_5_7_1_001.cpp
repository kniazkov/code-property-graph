#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    char buf[3];
    std::string::size_type n = s.copy(buf, 3, 1);
    assert(n == 3);
    assert(buf[0] == 'b');
    return 0;
}
