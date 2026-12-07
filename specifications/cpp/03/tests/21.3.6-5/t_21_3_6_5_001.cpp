#include <cassert>
#include <memory>
#include <string>

int main() {
    std::allocator<char> a;
    std::string s(a);
    assert(s.get_allocator() == a);
    return 0;
}
