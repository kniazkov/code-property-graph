#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    assert(s.end() - s.begin() == 3);
    return 0;
}
