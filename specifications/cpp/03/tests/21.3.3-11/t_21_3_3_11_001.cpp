#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    s.reserve(50);
    assert(s.capacity() >= 50);
    return 0;
}
