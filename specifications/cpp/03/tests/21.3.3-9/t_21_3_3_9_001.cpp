#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(s.capacity() >= s.size());
    return 0;
}
