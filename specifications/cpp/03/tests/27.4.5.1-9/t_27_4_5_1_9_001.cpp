#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::showpoint(os);
    return ((os.flags() & std::ios_base::showpoint) != 0) ? 0 : 1;
}
