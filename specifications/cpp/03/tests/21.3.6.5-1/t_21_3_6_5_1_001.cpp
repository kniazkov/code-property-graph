#include <cassert>
#include <string>

int main() {
    std::string s("aaab");
    assert(s.find_first_not_of(std::string("a")) == 3);
    return 0;
}
