#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.append("cdef", 2);
    assert(s == "abcd");
    return 0;
}
