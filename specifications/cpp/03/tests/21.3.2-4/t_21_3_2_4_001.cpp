#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(s.rend() - s.rbegin() == 3);
    return 0;
}
