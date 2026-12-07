#include <cassert>
#include <string>

int main() {
    std::string s;
    s.assign("cdef", 2);
    assert(s == "cd");
    return 0;
}
