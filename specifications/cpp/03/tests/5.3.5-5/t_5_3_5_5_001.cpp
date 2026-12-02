struct Item {
    ~Item() {}
};

int main() {
    Item* pointer = new Item;
    delete pointer;
    return 0;
}
