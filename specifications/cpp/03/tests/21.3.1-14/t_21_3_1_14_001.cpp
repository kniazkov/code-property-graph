#include <cassert>
#include <string>

int main() {
    std::string s(3, 'x');
    assert(s.size() == 3);
    assert(s.capacity() >= s.size());
    assert(s == "xxx");
    return 0;
}
