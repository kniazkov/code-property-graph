#include <cassert>
#include <string>

int main() {
    std::string a("abcdef");
    assert(a.compare(2, 2, "cdef", 2) == 0);
    return 0;
}
