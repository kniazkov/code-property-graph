#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    s.resize(2);
    assert(s == "ab");
    s.resize(4, 'x');
    assert(s == "abxx");
    return 0;
}
