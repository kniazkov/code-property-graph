#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::showbase(os);
    return ((os.flags() & std::ios_base::showbase) != 0) ? 0 : 1;
}
