#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    std::showpos(os);
    return ((os.flags() & std::ios_base::showpos) != 0) ? 0 : 1;
}
