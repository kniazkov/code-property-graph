#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream_iterator<int> it(os, "|");
    it = 3;
    assert(os.str() == "3|");
    return 0;
}
