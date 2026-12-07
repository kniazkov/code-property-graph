#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find(std::string("bc")) == 1);
    return 0;
}
