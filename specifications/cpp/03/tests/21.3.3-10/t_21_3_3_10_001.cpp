#include <cassert>
#include <string>

int main() {
    std::string s;
    s.reserve(100);
    assert(s.capacity() >= 100);
    return 0;
}
