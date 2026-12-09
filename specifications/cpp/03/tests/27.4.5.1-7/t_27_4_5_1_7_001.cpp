#include <ios>
#include <sstream>

int main() {
    std::ostringstream os;
    os.setf(std::ios_base::showbase);
    std::noshowbase(os);
    return ((os.flags() & std::ios_base::showbase) == 0) ? 0 : 1;
}
