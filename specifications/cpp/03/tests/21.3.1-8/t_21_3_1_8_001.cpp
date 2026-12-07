#include <cassert>
#include <string>

int main() {
    std::string s("abc", 2);
    assert(s.size() == 2);
    assert(s.capacity() >= s.size());
    assert(s == "ab");
    return 0;
}
