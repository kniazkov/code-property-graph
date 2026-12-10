int main() {
    bool caught = false;
    try { throw 3.5; }
    catch (...) { caught = true; }
    return caught ? 0 : 1;
}
