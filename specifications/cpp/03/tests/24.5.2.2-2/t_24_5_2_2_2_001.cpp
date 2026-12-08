#include <cassert>
#include <iterator>
#include <sstream>

int main() {
    std::ostringstream os;
    std::ostream_iterator<int> it(os, " ");
    std::ostream_iterator<int>& ref = *it;
    ref = 4;
    assert(os.str() == "4 ");
    return 0;
}
