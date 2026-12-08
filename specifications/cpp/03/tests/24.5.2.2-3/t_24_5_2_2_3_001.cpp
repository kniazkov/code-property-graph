#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream_iterator<int> it(os, " ");
    std::ostream_iterator<int>& ref = ++it;
    ref = 5;
    assert(os.str() == "5 ");
    return 0;
}
