#include <cassert>
#include <string>

int main() {
    std::basic_string<char> s("abc");
    assert(s.size() == 3);
    return 0;
}
