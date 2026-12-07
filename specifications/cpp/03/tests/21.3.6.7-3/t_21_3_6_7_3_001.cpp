#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    assert(s.substr(2, 100) == "cdef");
    return 0;
}
